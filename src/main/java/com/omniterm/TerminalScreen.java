package com.omniterm;

import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * AE2 风格的全息终端界面：
 * 顶部搜索框 + 物品/合成页签；左侧物品网格；右侧信息列；
 * 底部玩家背包面板（左键把一组存入附近容器，Shift+左键存入全部同类，右键存入 1 个）。
 */
public final class TerminalScreen extends Screen {
    private static final int CELL = 18;
    private static final int GAP = 10;
    private static final int INFO_W = 150;
    private static final int TOP_AREA = 44;
    private static final int HELP_AREA = 18;

    private final StorageService service = StorageService.get();
    private final OmniConfig cfg = OmniConfig.get();
    private EditBox searchBox;
    private boolean craftTab;
    private int scroll;

    private int left;
    private int top;
    private int panelW;
    private int panelH;
    private int gridX;
    private int gridY;
    private int gridW;
    private int gridH;
    private int cols;
    private int rows;
    private int infoX;
    private int invX;
    private int invY;
    private int invH;
    private int hotY;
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
        cols = cfg.gridColumns;
        rows = cfg.gridRows;
        gridW = cols * CELL;
        gridH = rows * CELL;
        invH = cfg.showInventory ? 4 * CELL + 4 : 0;
        panelW = GAP + gridW + GAP + INFO_W + GAP;
        panelH = TOP_AREA + gridH + (cfg.showInventory ? 8 + invH : 0) + HELP_AREA;

        left = (width - panelW) / 2 + cfg.guiOffsetX;
        top = (height - panelH) / 2 + cfg.guiOffsetY;
        left = Math.max(0, Math.min(Math.max(0, width - panelW), left));
        top = Math.max(0, Math.min(Math.max(0, height - panelH), top));

        gridX = left + GAP;
        gridY = top + TOP_AREA;
        infoX = gridX + gridW + GAP;
        invX = gridX;
        invY = gridY + gridH + 8;
        hotY = invY + 3 * CELL + 4;
        tabY = top + 24;
        tabItemsX = infoX;
        tabCraftX = infoX + 46;
        refreshX = infoX;
        refreshY = gridY + 128;

        searchBox = new EditBox(font, gridX, top + 24, gridW, 14, Component.literal("搜索"));
        searchBox.setHint(Component.literal("搜索物品 / 配方..."));
        searchBox.setMaxLength(50);
        searchBox.setResponder(s -> scroll = 0);
        addRenderableWidget(searchBox);
        setInitialFocus(searchBox);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor gg, int mouseX, int mouseY, float delta) {
        // 面板与标题
        gg.fill(left, top, left + panelW, top + panelH, 0xF012161C);
        gg.outline(left, top, left + panelW, top + panelH, 0xFF3E7CB8);
        gg.text(font, Component.literal("OMNI TERMINAL · 全息终端"), gridX, top + 8, 0xFF8FD3FF);

        drawTab(gg, tabItemsX, tabY, "物品", !craftTab);
        if (cfg.showCraftingTab) drawTab(gg, tabCraftX, tabY, "合成", craftTab);

        // 物品网格
        gg.fill(gridX - 2, gridY - 2, gridX + gridW + 2, gridY + gridH + 2, 0xFF0B0E12);
        gg.outline(gridX - 2, gridY - 2, gridX + gridW + 2, gridY + gridH + 2, 0xFF2B4A6B);

        String query = searchBox != null ? searchBox.getValue() : "";
        boolean showCraft = craftTab && cfg.showCraftingTab;
        List<StorageService.ItemEntry> itemList = showCraft ? List.of() : service.filteredItems(query);
        List<StorageService.RecipeEntry> recipeList = showCraft ? service.filteredRecipes(query) : List.of();
        int total = showCraft ? recipeList.size() : itemList.size();
        int totalRows = Math.max(1, (total + cols - 1) / cols);
        int maxScroll = Math.max(0, totalRows - rows);
        if (scroll > maxScroll) scroll = maxScroll;
        if (scroll < 0) scroll = 0;
        int start = scroll * cols;

        for (int i = 0; i < cols * rows; i++) {
            int idx = start + i;
            if (idx >= total) break;
            int col = i % cols;
            int row = i / cols;
            int x = gridX + col * CELL;
            int y = gridY + row * CELL;
            boolean hover = mouseX >= x && mouseX < x + CELL && mouseY >= y && mouseY < y + CELL;
            gg.fill(x, y, x + CELL, y + CELL, hover ? 0xFF2A3B4D : 0xFF161C24);
            if (showCraft) {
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
        int trackX = gridX + gridW + 2;
        gg.fill(trackX, gridY, trackX + 3, gridY + gridH, 0xFF0B0E12);
        int thumbH = Math.max(10, gridH * rows / Math.max(rows, totalRows));
        int thumbY = gridY + (gridH - thumbH) * scroll / Math.max(1, maxScroll);
        gg.fill(trackX, thumbY, trackX + 3, thumbY + thumbH, 0xFF4A90D9);

        // 右侧信息列
        gg.text(font, Component.literal(showCraft ? "合成列表" : "物品列表"), infoX, gridY, 0xFF9CDCFE);
        gg.text(font, Component.literal("共 " + total + " 项"), infoX, gridY + 12, 0xFFB0B8C4);
        gg.text(font, Component.literal(trim(service.status(), INFO_W)), infoX, gridY + 28, 0xFFE6C07B);
        gg.text(font, Component.literal(service.isQuickShulker() ? "快捷潜影盒: 已安装" : "快捷潜影盒: 未安装"),
                infoX, gridY + 46, service.isQuickShulker() ? 0xFF7FD17F : 0xFF888888);
        gg.text(font, Component.literal(service.hasCraftingTable() ? "工作台: 附近有" : "工作台: 附近无"),
                infoX, gridY + 58, service.hasCraftingTable() ? 0xFF7FD17F : 0xFF888888);
        if (cfg.showInventory) {
            gg.text(font, Component.literal("背包操作"), infoX, gridY + 76, 0xFF9CDCFE);
            gg.text(font, Component.literal("左键 存入一组"), infoX, gridY + 88, 0xFFB0B8C4);
            gg.text(font, Component.literal("Shift 存入全部"), infoX, gridY + 100, 0xFFB0B8C4);
            gg.text(font, Component.literal("右键 存入 1 个"), infoX, gridY + 112, 0xFFB0B8C4);
        }

        boolean hoverRefresh = inRect(mouseX, mouseY, refreshX, refreshY, 76, 14);
        gg.fill(refreshX, refreshY, refreshX + 76, refreshY + 14, hoverRefresh ? 0xFF2A5A8C : 0xFF1B3550);
        gg.outline(refreshX, refreshY, refreshX + 76, refreshY + 14, 0xFF4A90D9);
        gg.centeredText(font, Component.literal("重新扫描"), refreshX + 38, refreshY + 3, 0xFFE0E0E0);

        // 玩家背包面板
        if (cfg.showInventory && minecraft != null && minecraft.player != null) {
            var inv = minecraft.player.getInventory();
            for (int row = 0; row < 3; row++) {
                for (int col = 0; col < 9; col++) {
                    drawSlot(gg, inv.getItem(9 + row * 9 + col), invX + col * CELL, invY + row * CELL, mouseX, mouseY);
                }
            }
            for (int col = 0; col < 9; col++) {
                drawSlot(gg, inv.getItem(col), invX + col * CELL, hotY, mouseX, mouseY);
            }
        }

        gg.text(font, Component.literal("物品: 左键 一组 · 右键 1 个 · Shift 全部  |  背包: 点击存入附近容器"),
                gridX, top + panelH - 13, 0xFF8A96A8);

        super.extractRenderState(gg, mouseX, mouseY, delta);
    }

    private void drawSlot(GuiGraphicsExtractor gg, ItemStack stack, int x, int y, int mouseX, int mouseY) {
        boolean hover = mouseX >= x && mouseX < x + CELL && mouseY >= y && mouseY < y + CELL;
        gg.fill(x, y, x + CELL, y + CELL, hover ? 0xFF2A3B4D : 0xFF161C24);
        if (!stack.isEmpty()) {
            gg.item(stack, x + 1, y + 1);
            if (stack.getCount() > 1) {
                String c = countText(stack.getCount());
                gg.text(font, c, x + CELL - 1 - font.width(c), y + CELL - 9, 0xFFFFFF, true);
            }
            if (hover) gg.setTooltipForNextFrame(font, stack, mouseX, mouseY);
        }
    }

    private void drawTab(GuiGraphicsExtractor gg, int x, int y, String label, boolean active) {
        gg.fill(x, y, x + 42, y + 14, active ? 0xFF2A5A8C : 0xFF16222E);
        gg.outline(x, y, x + 42, y + 14, active ? 0xFF6FB6FF : 0xFF2B4A6B);
        gg.centeredText(font, Component.literal(label), x + 21, y + 3, active ? 0xFFFFFFFF : 0xFF9FB0C2);
    }

    private String trim(String s, int maxWidth) {
        if (s == null) return "";
        if (font.width(s) <= maxWidth) return s;
        String out = s;
        while (out.length() > 1 && font.width(out + "…") > maxWidth) out = out.substring(0, out.length() - 1);
        return out + "…";
    }

    private static boolean inRect(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private static String countText(long n) {
        if (n >= 1_000_000L) return (n / 100_000L) / 10.0 + "M";
        if (n >= 10_000L) return (n / 1000L) + "K";
        return Long.toString(n);
    }

    private int inventoryIndexAt(double mx, double my) {
        if (!cfg.showInventory) return -1;
        int col = (int) Math.floor((mx - invX) / CELL);
        if (col < 0 || col >= 9) return -1;
        int row = (int) Math.floor((my - invY) / CELL);
        if (row >= 0 && row < 3) return 9 + row * 9 + col;
        if (my >= hotY && my < hotY + CELL) return col;
        return -1;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();
        int button = event.button();
        boolean shift = event.hasShiftDown();

        if (inRect(mx, my, tabItemsX, tabY, 42, 14)) {
            craftTab = false;
            scroll = 0;
            return true;
        }
        if (cfg.showCraftingTab && inRect(mx, my, tabCraftX, tabY, 42, 14)) {
            craftTab = true;
            scroll = 0;
            return true;
        }
        if (inRect(mx, my, refreshX, refreshY, 76, 14)) {
            if (service.mode() == StorageService.Mode.IDLE) service.startScan(minecraft);
            return true;
        }
        if (mx >= gridX && mx < gridX + gridW && my >= gridY && my < gridY + gridH) {
            int col = (int) Math.floor((mx - gridX) / CELL);
            int row = (int) Math.floor((my - gridY) / CELL);
            int idx = scroll * cols + row * cols + col;
            if (searchBox != null) setFocused(searchBox);
            String query = searchBox != null ? searchBox.getValue() : "";
            if (craftTab && cfg.showCraftingTab) {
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
        int invIdx = inventoryIndexAt(mx, my);
        if (invIdx >= 0 && minecraft != null && minecraft.player != null) {
            ItemStack st = minecraft.player.getInventory().getItem(invIdx);
            if (!st.isEmpty()) {
                int amount = button == 1 ? 1 : st.getCount();
                service.requestDeposit(minecraft, invIdx, st, amount, shift);
            }
            if (searchBox != null) setFocused(searchBox);
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mouseX >= gridX && mouseX < gridX + gridW && mouseY >= gridY && mouseY < gridY + gridH) {
            String query = searchBox != null ? searchBox.getValue() : "";
            boolean showCraft = craftTab && cfg.showCraftingTab;
            int total = showCraft ? service.filteredRecipes(query).size() : service.filteredItems(query).size();
            int maxScroll = Math.max(0, (total + cols - 1) / cols - rows);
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
