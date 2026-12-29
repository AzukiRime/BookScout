package smoke;
import com.mojang.blaze3d.platform.InputConstants;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.event.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.*;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.item.trading.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceLocation;
import java.util.Arrays;

@Mod("booktest")
public class Smoke {
    int phase, age, rolls, time;
    Minecraft mc;
    MerchantScreen screen;
    MerchantOffers last;
    KeyMapping key;
    public Smoke() { NeoForge.EVENT_BUS.addListener(this::tick); }
    void press(int keyCode) {
        var down = new ScreenEvent.KeyPressed.Pre(mc.screen,keyCode,0,0);
        NeoForge.EVENT_BUS.post(down);
        NeoForge.EVENT_BUS.post(new ScreenEvent.KeyReleased.Pre(mc.screen,keyCode,0,0));
        if (!down.isCanceled()) throw new AssertionError("hotkey ignored");
    }
    Button button(String text) {
        return mc.screen.children().stream().filter(v -> v instanceof Button b && b.visible && b.getMessage().getString().contains(text))
           .map(Button.class::cast).findFirst().orElseThrow(()->new AssertionError("missing button "+text));
    }
    void shot(String name) {
        Screenshot.grab(mc.gameDirectory, name+".png", mc.getMainRenderTarget(), System.out::println);
    }
    EditBox priceBox() {
        return mc.screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast)
                .filter(box -> box.getMessage().getString().contains("价格上限")).findFirst().orElseThrow();
    }
    void checkPrice() {
        var ench=mc.level.registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                .getHolder(ResourceLocation.parse("farmersdelight:backstabbing")).orElseThrow();
        var book=EnchantedBookItem.createForEnchantment(new EnchantmentInstance(ench,2));
        var offers=screen.getMenu().getOffers();
        offers.clear();
        var discounted=new MerchantOffer(new ItemCost(Items.EMERALD,14),
                java.util.Optional.of(new ItemCost(Items.BOOK,1)),book,12,1,0.05f);
        discounted.setSpecialPriceDiff(-4);
        offers.add(discounted);
        press(67); button("开始");
        offers.clear();
        offers.add(new MerchantOffer(new ItemCost(Items.BOOK,1),
                java.util.Optional.of(new ItemCost(Items.EMERALD,9)),book,12,1,0.05f));
        press(67); button("开始");
        offers.clear();
        offers.add(new MerchantOffer(new ItemCost(Items.DIAMOND,1),book,12,1,0.05f));
        discounted.setSpecialPriceDiff(-3);
        offers.add(discounted);
        press(67); button("停止"); press(67);
        System.out.println("BOOK_PRICE_PASS discounted=10 second_slot=9 rejected=diamond,11");
    }
    void next() { System.out.println("BOOK_STEP "+phase+" completed"); phase++; age=0; }
    void tick(ClientTickEvent.Post event) {
        mc = Minecraft.getInstance();
        if (mc.getOverlay()!=null) return;
        try {
            if (++time>1800) throw new AssertionError("timeout "+phase+" "+mc.screen);
            if (phase==0 && mc.screen instanceof TitleScreen) {
                key=Arrays.stream(mc.options.keyMappings).filter(k -> k.getName().equals("key.bookscout.toggle")).findFirst().orElseThrow();
                if(!key.matches(67,0)) throw new AssertionError("default C");
                var world = new LevelSettings("BookScout test",GameType.SURVIVAL,false,Difficulty.PEACEFUL,true,new GameRules(),WorldDataConfiguration.DEFAULT);
                next();
                mc.createWorldOpenFlows().createFreshLevel("BookTest-"+System.currentTimeMillis(),world,new WorldOptions(123L,false,false),
                    reg->reg.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).createWorldDimensions(),new TitleScreen());
                return;
            }
            if(mc.player==null || mc.level==null || mc.getSingleplayerServer()==null) return;
            age++;
            if (phase==1 && mc.screen==null && age>10) {
                var server=mc.getSingleplayerServer();
                var id=mc.player.getUUID();
                server.execute(()->{
                    var p=server.getPlayerList().getPlayer(id);
                    var v=new Villager(EntityType.VILLAGER,p.serverLevel());
                    v.setVillagerData(v.getVillagerData().setProfession(VillagerProfession.LIBRARIAN));
                    v.moveTo(p.getX()+1,p.getY(),p.getZ());
                    v.setNoAi(true);
                    p.serverLevel().addFreshEntity(v);
                    MerchantOffers initial=new MerchantOffers();
                    initial.add(new MerchantOffer(new ItemCost(Items.PAPER,24),new ItemStack(Items.EMERALD),12,1,0.05f));
                    v.setOffers(initial);
                    v.setTradingPlayer(p);
                    v.openTradingScreen(p,v.getDisplayName(),1);
                });
                next();
            } else if (phase==2 && mc.screen instanceof MerchantScreen s && age>12) {
                screen=s; last=s.getMenu().getOffers();
                shot("merchant");
                press(67);
                if (mc.screen==screen) throw new AssertionError("no picker");
                next();
            } else if (phase==3 && age==8) {
                EditBox box=(EditBox)mc.screen.children().stream().filter(EditBox.class::isInstance).findFirst().orElseThrow();
                box.setValue("farmersdelight");
                button("farmersdelight").onPress();
                button("最低等级").onPress();
                if(!priceBox().getValue().isEmpty()) throw new AssertionError("default price");
                priceBox().setValue("10");
                priceBox().setValue("-1");
                if(!priceBox().getValue().equals("10")) throw new AssertionError("negative price");
                next();
            } else if (phase==4 && age==10) {
                shot("picker");
                button("保存").onPress();
                if(mc.screen!=screen) throw new AssertionError("lost menu");
                screen.getMenu().setXp(1);
                press(67); button("开始");
                screen.getMenu().setXp(0);
                screen.getMenu().getSlot(0).set(new ItemStack(Items.EMERALD));
                press(67); button("开始");
                screen.getMenu().getSlot(0).set(ItemStack.EMPTY);
                checkPrice();
                next();
            } else if (phase==5 && age==18) {
                if(screen.getMenu().getOffers()==last) throw new AssertionError("no response");
                button("开始");
                key.setKey(InputConstants.Type.KEYSYM.getOrCreate(86));
                KeyMapping.resetMapping();
                last=screen.getMenu().getOffers();
                press(86);
                next();
            } else if(phase==6) {
                var offers=screen.getMenu().getOffers();
                if (last!=offers) { rolls++; last=offers; }
                var ench=mc.level.registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                       .getHolder(ResourceLocation.parse("farmersdelight:backstabbing")).orElseThrow();
                for (var o : offers) {
                    var stored=o.getResult().get(DataComponents.STORED_ENCHANTMENTS);
                    if(stored!=null && stored.getLevel(ench)>=2 && o.getCostA().is(Items.EMERALD)
                            && o.getCostA().getCount()<=10) {
                        System.out.println("BOOK_FOUND "+stored+" price "+o.getCostA().getCount()+" rolls "+rolls);
                        next();break;
                    }
                }
            } else if (phase==7 && age==16) {
                button("开始");
                if(last!=screen.getMenu().getOffers()) throw new AssertionError("overshot target");
                shot("hit");
                press(86);
                next();
            } else if (phase==8 && age==16) {
                if(last!=screen.getMenu().getOffers()) throw new AssertionError("rerolled initial match");
                button("开始");
                button("选书").onPress();
                if(!priceBox().getValue().equals("10")) throw new AssertionError("lost price");
                button("清除限价").onPress();
                if(!priceBox().getValue().isEmpty()) throw new AssertionError("clear price");
                EditBox box=(EditBox)mc.screen.children().stream().filter(EditBox.class::isInstance).findFirst().orElseThrow();
                box.setValue("minecraft:mending");
                button("minecraft").onPress();
                button("保存并开始").onPress();
                button("停止");
                next();
            } else if (phase==9 && age==20) {
                button("停止");
                mc.player.closeContainer();
                next();
            } else if (phase==10 && age==8) {
                mc.level.disconnect();
                mc.disconnect();
                System.out.println("BOOK_PASS");
                mc.stop();
            }
        } catch(Throwable e) {
            e.printStackTrace();System.out.println("BOOK_FAIL "+phase);mc.stop();
        }
    }
}
