package bookscout;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Holder.Reference;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.item.enchantment.Enchantment;

import java.util.*;

final class Picker extends Screen {
    interface Accept {
        void save(Reference<Enchantment> choice, int level, int maxEmeralds, boolean start);
    }
    private final List<Reference<Enchantment>> all;
    private List<Reference<Enchantment>> results;
    private final List<Button> rows = new ArrayList<>();
    private final Accept accept;
    private Reference<Enchantment> selected;
    private int minimum, page, x, y, bottom;
    private String query = "";
    private String priceText;
    private Button prev, next, level, save, start;

    Picker(Registry<Enchantment> registry, Reference<Enchantment> selected, int minimum, int maxEmeralds, Accept accept) {
        super(Component.literal("选择附魔书"));
        this.selected = selected;
        this.minimum = minimum;
        priceText = maxEmeralds == 0 ? "" : Integer.toString(maxEmeralds);
        this.accept = accept;
        all = registry.holders().sorted(Comparator
                .comparing((Reference<Enchantment> h) -> !h.is(EnchantmentTags.TRADEABLE))
                .thenComparing(h -> h.key().location().toString())).toList();
    }

    private Button button(int dx, int top, int w, String label, Runnable action) {
        return addRenderableWidget(Button.builder(Component.literal(label), b -> action.run())
                .bounds(x + dx, top, w, 20).build());
    }

    @Override protected void init() {
        rows.clear();
        int size = Math.clamp((height - 171) / 21, 2, 9);
        x = (width - 288) / 2;
        y = (height - (size * 21 + 157)) / 2;
        bottom = y + 45 + size * 21;
        EditBox search = addRenderableWidget(new EditBox(font, x + 1, y + 20, 286, 18,
                Component.literal("搜索附魔")));
        search.setMaxLength(128);
        search.setHint(Component.literal("搜索中文名、附魔 ID 或模组 ID").withColor(0x9099AB));
        search.setValue(query);
        search.setResponder(s -> { query = s; page = 0; filter(); });
        for (int i = 0; i < size; i++) {
            int row = i;
            rows.add(button(0, y + 44 + i * 21, 288, "", () -> {
                var choice = results.get(page * rows.size() + row);
                if (choice != selected) minimum = 1;
                selected = choice;
                refresh();
            }));
        }
        prev = button(0, bottom, 62, "上一页", () -> changePage(-1));
        next = button(226, bottom, 62, "下一页", () -> changePage(1));
        level = button(195, bottom + 25, 93, "", () -> {
            minimum = minimum >= selected.value().getMaxLevel() ? 1 : minimum + 1;
            refresh();
        });
        level.setTooltip(Tooltip.create(Component.literal("点击切换最低等级，达到或超过就停止")));
        EditBox price = addRenderableWidget(new EditBox(font, x + 131, bottom + 51, 60, 18,
                Component.literal("绿宝石价格上限")));
        price.setFilter(s -> s.matches("[0-9]{0,4}"));
        price.setHint(Component.literal("不限").withColor(0x9099AB));
        price.setValue(priceText);
        price.setResponder(s -> priceText = s);
        price.setTooltip(Tooltip.create(Component.literal("按折扣后价格筛选，等于上限也会命中。留空或填 0 不限价。")));
        button(195, bottom + 50, 93, "清除限价", () -> price.setValue(""));
        button(0, bottom + 89, 60, "取消", this::onClose);
        save = button(64, bottom + 89, 86, "保存", () -> finish(false));
        start = button(154, bottom + 89, 134, "保存并开始刷新", () -> finish(true));
        filter();
    }

    private void filter() {
        String q = query.trim().toLowerCase(Locale.ROOT);
        results = all.stream().filter(h -> h.key().location().toString().contains(q)
                || h.value().description().getString().toLowerCase(Locale.ROOT).contains(q)).toList();
        refresh();
    }

    private int pages() { return Math.max(1, (results.size() + rows.size() - 1) / rows.size()); }

    private void changePage(int delta) {
        page += delta;
        refresh();
    }

    private void refresh() {
        page = Math.clamp(page, 0, pages() - 1);
        prev.active = page > 0;
        next.active = page + 1 < pages();
        for (int i = 0; i < rows.size(); i++) {
            Button b = rows.get(i);
            int index = page * rows.size() + i;
            b.visible = index < results.size();
            if (!b.visible) continue;
            var h = results.get(index);
            var id = h.key().location();
            String name = h.value().description().getString();
            String text = name + "   §7" + id.getNamespace() + "  ·  " + h.value().getMaxLevel() + " 级";
            b.setMessage(Component.literal((h == selected ? "§a✓ " : "") + text));
            b.setTooltip(Tooltip.create(Component.literal(name + "\n" + id + "\n"
                    + (h.is(EnchantmentTags.TRADEABLE) ? "列入常规交易标签" : "未列入常规交易标签，可能刷不到"))));
        }
        start.active = save.active = selected != null;
        level.active = selected != null && selected.value().getMaxLevel() > 1;
        level.setMessage(Component.literal("最低等级  " + minimum));
    }

    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        g.fill(0, 0, width, height, 0xBE080912);
        g.fill(x - 7, y - 5, x + 295, bottom + 115, 0xFF1B1D29);
        g.renderOutline(x - 7, y - 5, 302, bottom + 120 - y, 0xFF9781C4);
        g.drawCenteredString(font, title, width / 2, y + 4, 0xF0DEFF);
        g.drawCenteredString(font, (page + 1) + " / " + pages() + "   ·   " + results.size() + " 项",
                width / 2, bottom + 6, 0xC8CADF);
        if (results.isEmpty()) g.drawCenteredString(font, "没有匹配的附魔", width / 2, y + 54, 0xDDDDDD);
        String name = selected == null ? "请从列表选择附魔" : "目标  " + selected.value().description().getString();
        g.drawString(font, font.plainSubstrByWidth(name, 190), x + 3, bottom + 31, 0xAAFFCC);
        g.drawString(font, "价格上限（绿宝石）", x + 3, bottom + 56, 0xAAFFCC);
        boolean uncommon = selected != null && !selected.is(EnchantmentTags.TRADEABLE);
        g.drawCenteredString(font, uncommon ? "未列入常规交易标签，可能刷不到" : "请使用未交易过的图书管理员",
                width / 2, bottom + 75, uncommon ? 0xFFBD77 : 0xB8BDD5);
        super.render(g, mx, my, partial);
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float partial) {}
    @Override public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        if (vertical != 0) changePage(vertical < 0 ? 1 : -1);
        return true;
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { minecraft.popGuiLayer(); }
    private void finish(boolean run) {
        onClose();
        accept.save(selected, minimum, priceText.isEmpty() ? 0 : Integer.parseInt(priceText), run);
    }
}
