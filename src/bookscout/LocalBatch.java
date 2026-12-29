package bookscout;

import com.mrbysco.retraining.CommonRetraining;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.trading.MerchantOffers;

import java.util.UUID;

/** One short slice of work, exclusively on the integrated server's main thread. */
public final class LocalBatch implements Runnable {
    private static final long BUDGET_NS = 6_000_000L;
    private static final ThreadLocal<LocalBatch> CURRENT = new ThreadLocal<>();
    private final MinecraftServer server;
    private final UUID owner;
    private final int container, remaining, minimum, maxEmeralds;
    private final ResourceLocation enchantment;
    private ServerPlayer player;
    private MerchantMenu menu;
    private Update update;
    private volatile boolean cancelled;
    volatile boolean done;
    int rolls;
    boolean matched;
    String error;

    LocalBatch(MinecraftServer server, UUID owner, int container, int remaining,
               ResourceLocation enchantment, int minimum, int maxEmeralds) {
        this.server = server;
        this.owner = owner;
        this.container = container;
        this.remaining = remaining;
        this.enchantment = enchantment;
        this.minimum = minimum;
        this.maxEmeralds = maxEmeralds;
    }

    private record Update(MerchantOffers offers, int level, int xp, boolean progress, boolean restock) {}

    // Only defer this exact player's synchronous Retraining update, never ordinary trading packets.
    public static boolean defer(ServerPlayer sender, int id, MerchantOffers offers, int level, int xp,
                                boolean progress, boolean restock) {
        LocalBatch job = CURRENT.get();
        if (job == null || job.player != sender || job.container != id ||
                sender.containerMenu != job.menu || job.menu.getOffers() != offers) return false;
        job.update = new Update(offers, level, xp, progress, restock);
        return true;
    }

    void cancel() { cancelled = true; }

    @Override public void run() {
        try {
            if (cancelled) return;
            player = server.getPlayerList().getPlayer(owner);
            if (player == null || !server.isSingleplayerOwner(player.getGameProfile()) ||
                    !player.connection.getConnection().isMemoryConnection() ||
                    !(player.containerMenu instanceof MerchantMenu m) || m.containerId != container) {
                error = "交易已结束，请重新打开交易界面";
                return;
            }
            menu = m;
            var target = server.registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                    .getHolder(enchantment).orElseThrow();
            long started = System.nanoTime();
            while (!cancelled) {
                if (player.containerMenu != menu || !player.isAlive() || !menu.stillValid(player) ||
                        menu.getTraderXp() != 0 || !BookScout.emptySlots(menu)) {
                    error = "交易状态已改变，已停止";
                    break;
                }
                MerchantOffers offers = menu.getOffers();
                if (offers.isEmpty()) {
                    error = "村民没有可用交易";
                    break;
                }
                for (var trade : offers) {
                    if (BookScout.matches(trade, target, minimum, maxEmeralds)) {
                        matched = true;
                        return;
                    }
                    if (trade.getUses() > 0) {
                        error = "只能刷新未交易过的村民";
                        return;
                    }
                }
                // Check the final roll too, even when it used up the time or count budget.
                if (cancelled || rolls >= remaining || (rolls > 0 && System.nanoTime() - started >= BUDGET_NS)) break;
                CURRENT.set(this);
                try {
                    CommonRetraining.resetTrades(player);
                } finally {
                    CURRENT.remove();
                }
                if (menu.getOffers() == offers || update == null || update.offers != menu.getOffers()) {
                    error = "未收到有效交易更新，请重新打开交易界面";
                    break;
                }
                rolls++;
            }
        } catch (RuntimeException failure) {
            com.mojang.logging.LogUtils.getLogger().error("Local trade refresh stopped", failure);
            error = "本地刷新失败，已停止";
        } finally {
            // Publish exactly the final offer list, including on cancellation.
            try {
                if (update != null && player.containerMenu == menu) {
                    player.sendMerchantOffers(container, update.offers, update.level, update.xp,
                            update.progress, update.restock);
                }
            } finally {
                done = true;
            }
        }
    }
}
