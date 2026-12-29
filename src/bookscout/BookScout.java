package bookscout;

import com.mojang.blaze3d.platform.InputConstants;
import com.mrbysco.retraining.CommonRetraining;
import com.mrbysco.retraining.platform.Services;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

@Mod(value = "bookscout", dist = Dist.CLIENT)
public final class BookScout {
    static java.util.function.BooleanSupplier searchFocused = () -> false;
    private final KeyMapping key = new KeyMapping("key.bookscout.toggle", KeyConflictContext.GUI,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_C, "key.categories.bookscout");
    private final Path config = FMLPaths.CONFIGDIR.get().resolve("bookscout.properties");
    private ResourceLocation selected;
    private int minimum = 1;
    private int maxEmeralds; // 0 keeps the original, unrestricted matching behavior.
    private MerchantScreen screen;
    private Holder.Reference<Enchantment> target;
    private Button select, toggle;
    private boolean active, held, timedOut;
    private String status;
    private MerchantOffers sentFor;
    private LocalBatch pending;
    private boolean local;
    private int count, ticks, sentAt;
    private static final int TIMEOUT = 120, LIMIT = 1000;

    public BookScout(IEventBus modBus) {
        modBus.addListener((RegisterKeyMappingsEvent event) -> event.register(key));
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(this::init);
        bus.addListener(this::renderStatus);
        bus.addListener(EventPriority.LOW, this::keyDown);
        bus.addListener(EventPriority.HIGHEST, this::keyUp);
        bus.addListener(this::mouse);
        bus.addListener(this::tick);
        bus.addListener((ScreenEvent.Closing e) -> { if (e.getScreen() == screen) clear(); });
        bus.addListener((RenderFrameEvent.Pre e) -> {
            if (sentFor != null && (pending == null || pending.done)) pump();
        });
        if (Files.isRegularFile(config)) {
            Properties p = new Properties();
            try (var reader = Files.newBufferedReader(config)) {
                p.load(reader);
                minimum = Math.clamp(Integer.parseInt(p.getProperty("minimum", "1")), 1, 255);
                selected = ResourceLocation.tryParse(p.getProperty("target", ""));
                maxEmeralds = Math.clamp(Integer.parseInt(p.getProperty("maxEmeralds", "0")), 0, 9999);
            } catch (IOException | IllegalArgumentException ex) {
                com.mojang.logging.LogUtils.getLogger().warn("Cannot read BookScout settings", ex);
            }
        }
    }

    private Registry<Enchantment> registry() {
        return Minecraft.getInstance().level.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
    }

    private void init(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof MerchantScreen s) || Minecraft.getInstance().level == null) return;
        if (s != screen) {
            clear();
            screen = s;
            target = selected == null ? null : registry().getHolder(selected).orElse(null);
            if (target != null) minimum = Math.min(minimum, target.value().getMaxLevel());
        }
        int x = s.getGuiLeft(), y = s.getGuiTop() - 22;
        select = Button.builder(Component.empty(), b -> openPicker())
                .bounds(x, y, 150, 20).build();
        toggle = Button.builder(Component.empty(), b -> toggle())
                .bounds(x + 153, y, s.getXSize() - 153, 20).build();
        event.addListener(select);
        event.addListener(toggle);
        updateLabel();
        updateButton();
    }

    private void updateLabel() {
        String name = target == null ? "选择附魔书" : target.value().description().getString() + " ≥ " + minimum;
        String price = maxEmeralds == 0 ? "" : "  ·  ≤" + maxEmeralds + " 绿宝石";
        select.setMessage(Component.literal(target == null ? name : "选书  ·  " + name + price));
        select.setTooltip(Tooltip.create(Component.literal(target == null ? "搜索原版和模组附魔" :
                name + price + "\n" + selected + "\n点击更改附魔、最低等级或价格上限")));
    }

    private void updateButton() {
        select.active = !active && sentFor == null;
        toggle.active = !timedOut && (active || sentFor == null);
        String action = active ? "停止 " + count : sentFor != null ? "等待返回" : "开始";
        toggle.setMessage(Component.literal(action + "  [" + key.getTranslatedKeyMessage().getString() + "]"));
    }

    private void renderStatus(ScreenEvent.Render.Post event) {
        if (screen == null || event.getScreen() != screen || Minecraft.getInstance().screen != screen
                || status == null || active) return;
        var g = event.getGuiGraphics();
        var font = Minecraft.getInstance().font;
        int x = screen.width / 2, y = screen.getGuiTop() + screen.getYSize() + 4;
        String line = font.plainSubstrByWidth(status, screen.getXSize() - 10);
        int half = font.width(line) / 2 + 5;
        g.fill(x - half, y, x + half, y + 15, 0xE0181724);
        g.drawCenteredString(font, line, x, y + 3, 0xFFE2AB);
    }

    private void openPicker() {
        if (active || sentFor != null) return;
        Minecraft.getInstance().pushGuiLayer(new Picker(registry(), target, minimum, maxEmeralds, (choice, level, price, start) -> {
            target = choice;
            selected = choice.key().location();
            minimum = level;
            maxEmeralds = price;
            if (!timedOut) status = null;
            updateLabel();
            Properties p = new Properties();
            p.setProperty("target", selected.toString());
            p.setProperty("minimum", Integer.toString(minimum));
            p.setProperty("maxEmeralds", Integer.toString(maxEmeralds));
            try (var writer = Files.newBufferedWriter(config)) {
                p.store(writer, "BookScout");
            } catch (IOException ex) {
                notifyPlayer("设置保存失败，本次游戏仍可使用");
            }
            if (start) toggle();
        }));
    }

    private boolean canHandle(Object s) {
        return screen != null && screen == s && Minecraft.getInstance().screen == screen
                && !(screen.getFocused() instanceof EditBox);
    }

    private void keyDown(ScreenEvent.KeyPressed.Pre e) {
        if (canHandle(e.getScreen()) && key.isActiveAndMatches(InputConstants.getKey(e.getKeyCode(), e.getScanCode()))
                && !searchFocused.getAsBoolean()) {
            e.setCanceled(true);
            if (!held) {
                held = true;
                toggle();
            }
        }
    }

    private void keyUp(ScreenEvent.KeyReleased.Pre e) {
        if (key.matches(e.getKeyCode(), e.getScanCode())) held = false;
    }

    private void mouse(ScreenEvent.MouseButtonPressed.Pre e) {
        if (!canHandle(e.getScreen())) return;
        if (key.isActiveAndMatches(InputConstants.Type.MOUSE.getOrCreate(e.getButton()))) {
            e.setCanceled(true);
            toggle();
        } else if ((active || sentFor != null) && !toggle.isMouseOver(e.getMouseX(), e.getMouseY())) {
            // Prevent a simultaneous manual Retraining click or a trade while a reply is outstanding.
            e.setCanceled(true);
        }
    }

    private void toggle() {
        if (timedOut) return;
        if (active) {
            if (pending != null) {
                pending.cancel();
                active = false;
                status = null;
                updateButton();
            } else {
                stop("已停止，共刷新 " + count + " 次");
            }
        } else if (sentFor == null && target == null) {
            openPicker();
        } else if (sentFor == null) {
            count = 0;
            active = true;
            var server = Minecraft.getInstance().getSingleplayerServer();
            local = server != null && !server.isPublished() && !Boolean.getBoolean("bookscout.serial");
            step();
        }
    }

    private void clear() {
        if (pending != null) pending.cancel();
        pending = null;
        active = held = timedOut = false;
        status = null;
        screen = null;
        sentFor = null;
        target = null;
        select = toggle = null;
    }

    private void tick(ClientTickEvent.Post event) {
        ticks++;
        pump();
    }

    private void pump() {
        if (screen == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.player.containerMenu != screen.getMenu()
                || (mc.screen != screen && !(mc.screen instanceof Picker))) {
            clear();
            return;
        }
        if (mc.screen == screen && (active || sentFor != null)) step();
    }

    private static int emeraldCost(MerchantOffer trade) {
        // getCostA includes discounts and demand. Modded trades may charge in either slot.
        var a = trade.getCostA();
        var b = trade.getCostB();
        return (a.is(Items.EMERALD) ? a.getCount() : 0) + (b.is(Items.EMERALD) ? b.getCount() : 0);
    }

    static boolean matches(MerchantOffer trade, Holder<Enchantment> target, int minimum, int maxEmeralds) {
        var stored = trade.getResult().get(DataComponents.STORED_ENCHANTMENTS);
        if (stored == null || stored.getLevel(target) < minimum) return false;
        if (maxEmeralds == 0) return true;
        int price = emeraldCost(trade);
        return price > 0 && price <= maxEmeralds;
    }

    static boolean emptySlots(MerchantMenu menu) {
        return !menu.getSlot(0).hasItem() && !menu.getSlot(1).hasItem() && !menu.getSlot(2).hasItem()
                && menu.getCarried().isEmpty();
    }

    private void step() {
        MerchantMenu menu = screen.getMenu();
        MerchantOffers offers = menu.getOffers();
        boolean expectMatch = false;
        // A packet replaces the list even if its contents are identical. A local batch
        // must also have finished on the server thread before reading its outcome.
        if (sentFor != null) {
            boolean finished = pending != null && pending.done;
            if (finished && pending.error != null) {
                String error = pending.error;
                sentFor = null;
                pending = null;
                timedOut = true;
                stop(error);
                return;
            }
            boolean waitingOnServer = pending != null && !finished;
            boolean waitingOnPacket = sentFor == offers && !(finished && pending.rolls == 0);
            if (waitingOnServer || waitingOnPacket) {
                if (ticks - sentAt >= TIMEOUT) {
                    if (pending != null) pending.cancel();
                    pending = null;
                    sentFor = null;
                    timedOut = true;
                    stop("刷新超时，请重新打开交易界面");
                }
                return;
            }
            sentFor = null;
            if (pending != null) {
                count += pending.rolls;
                expectMatch = pending.matched;
                pending = null;
                if (!active) {
                    stop("已停止，共刷新 " + count + " 次");
                    return;
                }
            } else if (!active) {
                updateButton();
                return;
            }
        }
        if (offers.isEmpty()) {
            stop("交易尚未加载，请稍后再试");
            return;
        }
        for (var trade : offers) {
            if (!matches(trade, target, minimum, maxEmeralds)) continue;
            var stored = trade.getResult().get(DataComponents.STORED_ENCHANTMENTS);
            int price = emeraldCost(trade);
            stop("§a找到 " + target.value().description().getString() + " " + stored.getLevel(target)
                    + (price > 0 ? "，" + price + " 颗绿宝石" : "")
                    + "，刷新 " + count + " 次");
            Minecraft.getInstance().player.playSound(SoundEvents.PLAYER_LEVELUP, 0.55f, 1.25f);
            return;
        }
        if (expectMatch) {
            timedOut = true;
            stop("交易结果不同步，请重新打开交易界面");
        } else if (!CommonRetraining.isVillager || menu.getTraderXp() != 0 ||
                offers.stream().anyMatch(t -> t.getUses() > 0)) {
            stop("只能刷新未交易过的村民");
        } else if (!emptySlots(menu)) {
            stop("请先清空交易栏和鼠标上的物品");
        } else if (count >= LIMIT) {
            stop("已刷新 " + LIMIT + " 次，请检查该村民能否出售目标附魔");
        } else {
            var mc = Minecraft.getInstance();
            var server = mc.getSingleplayerServer();
            sentFor = offers;
            sentAt = ticks;
            if (local && server != null && !server.isPublished()) {
                pending = new LocalBatch(server, mc.player.getUUID(), menu.containerId, LIMIT - count,
                        selected, minimum, maxEmeralds);
                server.execute(pending);
            } else {
                count++;
                Services.PLATFORM.sendResetTradesMessage();
            }
            updateButton();
        }
    }

    private void stop(String message) {
        active = false;
        updateButton();
        notifyPlayer(message);
    }

    private void notifyPlayer(String message) {
        status = message;
        var player = Minecraft.getInstance().player;
        if (player != null) player.displayClientMessage(Component.literal("[自动刷书] " + message), false);
    }
}
