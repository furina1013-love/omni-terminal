package com.omniterm;

import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * AE2 风格的全息终端界面：搜索框 + 物品/配方网格 + 状态区。
 * 左键拿取一组，右键拿取一个，Shift+左键拿取全部；合成页左键合成一次，Shift+左键合成到材料用尽。
 */
public final class TerminalScreen extends Screen {
    private static final int PANEL_W = 340;
    private static final int PANEL_H = 210;
    private static final int COLS = 9;
    private static final int ROWS = 6;
    private static final int CELL = 18;
    private static final int GRID_W = COLS * CELL;
    private static final int GRID_H = ROWS * CELL;

    private final StorageService service = StorageService.get();
    private EditBox searchBox;
    private boolean craftTab;
    private int scroll;
    private int left;
    private int top;
    private int gridX;
    private int gridY;
    private int tabItemsX;
    private int tabCraftX;
    private int tabY;
    private int refreshX;
    private int refreshY;

    public TerminalScreen() {
        super(Component.literal("Omni Terminal"));
    }

    @Override
    protected void init() {
        left = (width - PANEL_W) / 2;
        top = (height - PANEL_H) / 2;
        gridX = left + 10;
        gridY = top + 44;
        tabY = top + 24;
        tabItemsX = left + 214;
        tabCraftX = left + 260;
        refreshX = left + 214;
        refreshY = top + 186;
        searchBox = new EditBox(font, left + 10, top + 24, 198, 14, Component.literal("搜索"));
        searchBox.setHint(Component.literal("搜索物品 / 配方..."));
        searchBox.setMaxLength(50);
        searchBox.setResponder(s -> scroll = 0);
        addRenderableWidget(searchBox);
        if (!craftTab) setInitialFocus(searchBox);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor gg, int mouseX, int mouseY, float delta) {
        gg.fill(left, top, left + PANEL_W, top + PANEL_H, 0xF012161C);
        gg.outline(left, top, left + PANEL_W, top + PANEL_H, 0xFF3E7CB8);
        gg.text(font, Component.literal("OMNI TERMINAL · 全息终端"), left + 10, top + 8, 0xFF8FD3FF);

        drawTab(gg, tabItemsX, tabY, "物品", !craftTab);
        drawTab(gg, tabCraftX, tabY, "合成", craftTab);

        gg.fill(gridX - 2, gridY - 2, gridX + GRID_W + 2, gridY + GRID_H + 2, 0xFF0B0E12);
        gg.outline(gridX - 2, gridY - 2, gridX + GRID_W + 2, gridY + GRID_H + 2, 0xFF2B4A6B);

        String query = searchBox != null ? searchBox.getValue() : "";
        List<StorageService.ItemEntry> itemList = craftTab ? List.of() : service.filteredItems(query);
        List<StorageService.RecipeEntry> recipeList = craftTab ? service.filteredRecipes(query) : List.of();
        int total = craftTab ? recipeList.size() : itemList.size();
        int rows = Math.max(1, (total + COLS - 1) / COLS);
        int maxScroll = Math.max(0, rows - ROWS);
        if (scroll > maxScroll) scroll = maxScroll;
        if (scroll < 0) scroll = 0;
        int start = scroll * COLS;

        for (int i = 0; i < COLS * ROWS; i++) {
            int idx = start + i;
            if (idx >= total) break;
            int col = i % COLS;
            int row = i / COLS;
            int x = gridX + col * CELL;
            int y = gridY + row * CELL;
            boolean hover = mouseX >= x && mouseX < x + CELL && mouseY >= y && mouseY < y + CELL;
            gg.fill(x, y, x + CELL, y + CELL, hover ? 0xFF2A3B4D : 0xFF161C24);
            if (craftTab) {
                StorageService.RecipeEntry r = recipeList.get(idx);
                gg.item(r.result(), x + 1, y + 1);
                if (!r.craftable()) gg.fill(x, y, x + CELL, y + CELL, 0x90000000);
                if (hover) gg.setTooltipForNextFrame(font, r.result(), mouseX, mouseY);
            } else {
                StorageService.ItemEntry e = itemList.get(idx);
                gg.item(e.icon(), x + 1, y + 1);
                String c = countText(e.total());
                gg.text(font, c, x + CELL - 1 - font.width(c), y + CELL - 9, 0xFFFFFF, true);
                if (hover) gg.setTooltipForNextFrame(font, e.icon(), mouseX, mouseY);
            }
        }

        // 滚动条
        int trackX = gridX + GRID_W + 4;
        gg.fill(trackX, gridY, trackX + 4, gridY + GRID_H, 0xFF0B0E12);
        int thumbH = Math.max(12, GRID_H * ROWS / Math.max(ROWS, rows));
        int thumbY = gridY + (GRID_H - thumbH) * scroll / Math.max(1, maxScroll);
        gg.fill(trackX, thumbY, trackX + 4, thumbY + thumbH, 0xFF4A90D9);

        // 右侧信息区
        int rx = left + 184;
        gg.text(font, Component.literal(craftTab ? "合成列表" : "物品列表"), rx, gridY, 0xFF9CDCFE);
        gg.text(font, Component.literal("共 " + total + " 项"), rx, gridY + 12, 0xFFB0B8C4);
        gg.text(font, Component.literal(service.status()), rx, gridY + 30, 0xFFE6C07B);
        gg.text(font, Component.literal(service.isQuickShulker() ? "快捷潜影盒: 已安装" : "快捷潜影盒: 未安装"),
                rx, gridY + 50, service.isQuickShulker() ? 0xFF7FD17F : 0xFF888888);
        gg.text(font, Component.literal(service.hasCraftingTable() ? "工作台: 附近有" : "工作台: 附近无"),
                rx, gridY + 62, service.hasCraftingTable() ? 0xFF7FD17F : 0xFF888888);

        boolean hoverRefresh = inRect(mouseX, mouseY, refreshX, refreshY, 60, 14);
        gg.fill(refreshX, refreshY, refreshX + 60, refreshY + 14, hoverRefresh ? 0xFF2A5A8C : 0xFF1B3550);
        gg.outline(refreshX, refreshY, refreshX + 60, refreshY + 14, 0xFF4A90D9);
        gg.centeredText(font, Component.literal("重新扫描"), refreshX + 30, refreshY + 3, 0xFFE0E0E0);

        gg.text(font, Component.literal("左键 拿取一组 · 右键 拿取一个 · Shift+左键 全部 · 滚轮翻页"),
                left + 10, top + PANEL_H - 14, 0xFF8A96A8);

        super.extractRenderState(gg, mouseX, mouseY, delta);
    }

    private void drawTab(GuiGraphicsExtractor gg, int x, int y, String label, boolean active) {
        gg.fill(x, y, x + 42, y + 14, active ? 0xFF2A5A8C : 0xFF16222E);
        gg.outline(x, y, x + 42, y + 14, active ? 0xFF6FB6FF : 0xFF2B4A6B);
        gg.centeredText(font, Component.literal(label), x + 21, y + 3, active ? 0xFFFFFFFF : 0xFF9FB0C2);
    }

    private static boolean inRect(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private static String countText(long n) {
        if (n >= 1_000_000L) return (n / 100_000L) / 10.0 + "M";
        if (n >= 10_000L) return (n / 1000L) + "K";
        return Long.toString(n);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();
        int button = event.button();
        if (inRect(mx, my, tabItemsX, tabY, 42, 14)) {
            craftTab = false;
            scroll = 0;
            return true;
        }
        if (inRect(mx, my, tabCraftX, tabY, 42, 14)) {
            craftTab = true;
            scroll = 0;
            return true;
        }
        if (inRect(mx, my, refreshX, refreshY, 60, 14)) {
            if (service.mode() == StorageService.Mode.IDLE) service.startScan(minecraft);
            return true;
        }
        if (mx >= gridX && mx < gridX + GRID_W && my >= gridY && my < gridY + GRID_H) {
            int col = (int) ((mx - gridX) / CELL);
            int row = (int) ((my - gridY) / CELL);
            int idx = scroll * COLS + row * COLS + col;
            if (searchBox != null) setFocused(searchBox);
            String query = searchBox != null ? searchBox.getValue() : "";
            boolean shift = event.hasShiftDown();
            if (craftTab) {
                List<StorageService.RecipeEntry> list = service.filteredRecipes(query);
                if (idx < list.size()) service.requestCraft(minecraft, list.get(idx), shift);
            } else {
                List<StorageService.ItemEntry> list = service.filteredItems(query);
                if (idx < list.size()) {
                    int amount = button == 1 ? 1 : (shift ? Integer.MAX_VALUE : 64);
                    service.requestTake(minecraft, list.get(idx).item(), amount, shift);
                }
            }
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mouseX >= gridX && mouseX < gridX + GRID_W && mouseY >= gridY && mouseY < gridY + GRID_H) {
            String query = searchBox != null ? searchBox.getValue() : "";
            int total = craftTab ? service.filteredRecipes(query).size() : service.filteredItems(query).size();
            int maxScroll = Math.max(0, (total + COLS - 1) / COLS - ROWS);
            scroll = Math.max(0, Math.min(maxScroll, scroll - (int) Math.signum(scrollY)));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        service.cancel(minecraft);
        super.removed();
    }
}
