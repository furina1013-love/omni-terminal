package com.omniterm;

import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * 合成材料变种设置界面：针对一组可互相替换的材料，设置优先顺序（上移/下移）与是否允许使用（可用/禁用）。
 * 每次修改都会立即保存到 config/omni-terminal.json。
 */
public final class IngredientScreen extends Screen {
    private static final int ROW_H = 18;
    private static final int MAX_ROWS = 12;
    private static final int PANEL_W = 300;

    private final TerminalScreen parent;
    private final List<Holder<Item>> opts;
    private int left;
    private int top;
    private int panelH;
    private int scroll;

    public IngredientScreen(TerminalScreen parent, List<Holder<Item>> opts) {
        super(Component.literal("Craft Ingredient Options"));
        this.parent = parent;
        this.opts = opts;
    }

    @Override
    protected void init() {
        int rows = Math.min(MAX_ROWS, opts.size());
        panelH = 34 + rows * ROW_H + 30;
        left = (width - PANEL_W) / 2;
        top = (height - panelH) / 2;
    }

    private static boolean inRect(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private String trim(String s, int maxWidth) {
        if (s == null) return "";
        if (font.width(s) <= maxWidth) return s;
        String out = s;
        while (out.length() > 1 && font.width(out + "…") > maxWidth) out = out.substring(0, out.length() - 1);
        return out + "…";
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor gg, int mouseX, int mouseY, float delta) {
        gg.fill(left, top, left + PANEL_W, top + panelH, 0xF012161C);
        gg.outline(left, top, PANEL_W, panelH, 0xFF3E7CB8);
        gg.text(font, Component.literal("合成材料变种（↑↓ 调优先，点按钮切换可用）"), left + 12, top + 10, 0xFF8FD3FF);

        List<Holder<Item>> order = CraftPrefs.displayOrder(opts);
        String key = CraftPrefs.groupKey(opts);
        int rows = Math.min(MAX_ROWS, order.size());
        if (scroll > Math.max(0, order.size() - MAX_ROWS)) scroll = Math.max(0, order.size() - MAX_ROWS);
        for (int i = 0; i < rows; i++) {
            int idx = scroll + i;
            if (idx >= order.size()) break;
            Holder<Item> h = order.get(idx);
            Item item = h.value();
            int y = top + 30 + i * ROW_H;
            ItemStack stack = new ItemStack(item);
            gg.fill(left + 10, y, left + 26, y + 16, 0xFF1B2430);
            gg.item(stack, left + 11, y);
            gg.text(font, Component.literal(trim(stack.getHoverName().getString(), 122)), left + 30, y + 4, 0xFFFFFFFF);
            boolean disabled = CraftPrefs.isDisabled(key, item);
            boolean hoverToggle = inRect(mouseX, mouseY, left + 164, y, 52, 14);
            gg.fill(left + 164, y, left + 216, y + 14, disabled ? 0xFF3A1F1F : (hoverToggle ? 0xFF2A5A8C : 0xFF1B4A2A));
            gg.outline(left + 164, y, 52, 14, disabled ? 0xFF8A4A4A : 0xFF4A90D9);
            gg.centeredText(font, Component.literal(disabled ? "禁用" : "可用"), left + 190, y + 3, 0xFFFFFFFF);
            boolean hoverUp = inRect(mouseX, mouseY, left + 222, y, 14, 14);
            boolean hoverDown = inRect(mouseX, mouseY, left + 240, y, 14, 14);
            gg.fill(left + 222, y, left + 236, y + 14, hoverUp ? 0xFF2A5A8C : 0xFF1B3550);
            gg.outline(left + 222, y, 14, 14, 0xFF4A90D9);
            gg.centeredText(font, Component.literal("↑"), left + 229, y + 3, 0xFFFFFFFF);
            gg.fill(left + 240, y, left + 254, y + 14, hoverDown ? 0xFF2A5A8C : 0xFF1B3550);
            gg.outline(left + 240, y, 14, 14, 0xFF4A90D9);
            gg.centeredText(font, Component.literal("↓"), left + 247, y + 3, 0xFFFFFFFF);
            if (inRect(mouseX, mouseY, left + 10, y, 240, 16)) gg.setTooltipForNextFrame(font, stack, mouseX, mouseY);
        }
        if (order.size() > MAX_ROWS) {
            gg.text(font, Component.literal("滚轮翻页 " + (scroll + 1) + "-" + (scroll + rows) + "/" + order.size()),
                    left + 12, top + 30 + MAX_ROWS * ROW_H + 2, 0xFFB0B8C4);
        }
        int by = top + panelH - 22;
        drawButton(gg, left + 12, by, 60, 14, "重置", inRect(mouseX, mouseY, left + 12, by, 60, 14));
        drawButton(gg, left + PANEL_W - 76, by, 64, 14, "完成", inRect(mouseX, mouseY, left + PANEL_W - 76, by, 64, 14));
        super.extractRenderState(gg, mouseX, mouseY, delta);
    }

    private void drawButton(GuiGraphicsExtractor gg, int x, int y, int w, int h, String label, boolean hover) {
        gg.fill(x, y, x + w, y + h, hover ? 0xFF2A5A8C : 0xFF1B3550);
        gg.outline(x, y, w, h, 0xFF4A90D9);
        gg.centeredText(font, Component.literal(label), x + w / 2, y + (h - 8) / 2, 0xFFFFFFFF);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();
        int by = top + panelH - 22;
        if (inRect(mx, my, left + 12, by, 60, 14)) {
            CraftPrefs.reset(opts);
            return true;
        }
        if (inRect(mx, my, left + PANEL_W - 76, by, 64, 14)) {
            onClose();
            return true;
        }
        List<Holder<Item>> order = CraftPrefs.displayOrder(opts);
        for (int i = 0; i < Math.min(MAX_ROWS, order.size()); i++) {
            int idx = scroll + i;
            if (idx >= order.size()) break;
            Item item = order.get(idx).value();
            int y = top + 30 + i * ROW_H;
            if (my < y || my >= y + 14) continue;
            if (mx >= left + 164 && mx < left + 216) {
                CraftPrefs.toggleDisabled(opts, item);
                return true;
            }
            if (mx >= left + 222 && mx < left + 236) {
                CraftPrefs.move(opts, item, -1);
                return true;
            }
            if (mx >= left + 240 && mx < left + 254) {
                CraftPrefs.move(opts, item, 1);
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int maxScroll = Math.max(0, opts.size() - MAX_ROWS);
        scroll = Math.max(0, Math.min(maxScroll, scroll - (int) Math.signum(scrollY)));
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        if (minecraft != null) minecraft.setScreen(parent);
    }
}
