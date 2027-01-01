package com.omniterm;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import org.lwjgl.glfw.GLFW;

/**
 * AE2 风格的全息终端界面。
 * 物品页：左键把物品拿到鼠标上（像背包里拾起一样），右键拿 1 个，Shift+左键全部直接进背包；
 * 背包面板：空手点击拾起（左键整组/右键半组），手上有物品时左键放下/合并/交换、右键放 1 个，Shift+左键存入全部。
 * 合成页：每个产物只显示一个格子，点击选中后在右侧选择配方并合成。
 */
public final class TerminalScreen extends Screen {
    private static final int CELL = 18;
    private static final int GAP = 10;
    private static final int INFO_W = 150;
    private static final int TOP_AREA = 44;
    private static final int HELP_AREA = 18;
    private static final int MIN_PANEL_H = 322;

    private final StorageService service = StorageService.get();
    private final OmniConfig cfg = OmniConfig.get();
    private EditBox searchBox;
    private boolean craftTab;
    private int scroll;
    private Item selectedRecipeItem;
    private int selectedVariant;
    private final Deque<Runnable> pendingActions = new ArrayDeque<>();
    private boolean dragging;
    private boolean dragShift;
    private int dragButton;
    private int lastDragKey = -1;
    private boolean globalView;
    private int zoneBtnX, zoneBtnY, manageBtnX, manageBtnY;
    private double lastMouseX = -1;
    private double lastMouseY = -1;
    private boolean openingChild;
    private static String lastQuery = "";
    private final List<Integer> dragSlots = new ArrayList<>();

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
    private int craftOnceX;
    private int craftOnceY;
    private int craftAllX;
    private int switchX;
    private int switchY;
    private int outputX;
    private int outputY;
    private int craftQtyY;
    private int craftQtyMinusX;
    private int craftQtyPlusX;
    private int craftModeX;
    private int showCraftableX;
    private int showCraftableY;
    private int craftOnlyX;
    private int craftOnlyY;
    private int sortBtnX;
    private int sortBtnY;
    private boolean containerTab;
    private int containerTabX;
    private int histBtnX;
    private int histBtnY;
    private int takeSelX;
    private int takeSelY;
    private int depositAllX;
    private int depositAllY;
    private int restockX;
    private int restockY;
    private int organizeX;
    private int organizeY;
    private int queueBtnX;
    private int queueBtnY;
    private EditBox noteBox;
    private final java.util.Set<String> selectedKeys = new java.util.LinkedHashSet<>();

    public static String currentQuery() {
        return lastQuery;
    }

    private static String sortLabel() {
        return switch (OmniConfig.get().sortMode) {
            case 1 -> "排序:数量↓";
            case 2 -> "排序:数量↑";
            default -> "排序:名称";
        };
    }

    public TerminalScreen() {
        super(Component.literal("Omni Terminal"));
    }

    @Override
    protected void init() {
        openingChild = false;
        craftTab = cfg.lastTab == 1 && cfg.showCraftingTab;
        containerTab = cfg.lastTab == 2;
        cols = cfg.gridColumns;
        rows = cfg.gridRows;
        gridW = cols * CELL;
        gridH = rows * CELL;
        invH = cfg.showInventory ? 4 * CELL + 4 : 0;
        panelW = GAP + gridW + GAP + INFO_W + GAP;
        panelH = Math.max(MIN_PANEL_H, TOP_AREA + gridH + (cfg.showInventory ? 8 + invH : 0) + HELP_AREA);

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
        refreshY = top + panelH - HELP_AREA - 16;
        craftOnceX = infoX;
        craftOnceY = gridY + 186;
        craftAllX = infoX + 70;
        switchX = infoX + 86;
        switchY = gridY + 84;
        outputX = infoX;
        outputY = gridY + 202;
        craftQtyY = gridY + 168;
        craftQtyMinusX = infoX + 24;
        craftQtyPlusX = infoX + 92;
        craftModeX = infoX + 114;
        showCraftableX = infoX;
        showCraftableY = gridY + 152;
        craftOnlyX = infoX + 92;
        craftOnlyY = tabY;
        sortBtnX = infoX + 70;
        sortBtnY = gridY + 8;
        containerTabX = infoX + 92;
        craftOnlyX = infoX;
        craftOnlyY = gridY + 152;
        histBtnX = infoX + 80;
        histBtnY = refreshY;
        takeSelX = infoX;
        takeSelY = gridY + 182;
        depositAllX = infoX;
        depositAllY = gridY + 198;
        restockX = infoX;
        restockY = gridY + 216;
        organizeX = infoX + 98;
        organizeY = gridY + 198;
        queueBtnX = infoX;
        queueBtnY = gridY + 224;
        noteBox = new EditBox(font, infoX, gridY + 142, 140, 14, Component.literal("备注"));
        noteBox.setMaxLength(24);
        noteBox.setHint(Component.literal("备注（回车保存）"));
        addRenderableWidget(noteBox);
        noteBox.setVisible(false);
        zoneBtnX = infoX;
        zoneBtnY = top + 6;
        manageBtnX = infoX + 76;
        manageBtnY = top + 6;

        searchBox = new EditBox(font, gridX, top + 24, gridW, 14, Component.literal("搜索"));
        searchBox.setHint(Component.literal("搜索物品 / 配方..."));
        searchBox.setMaxLength(50);
        searchBox.setResponder(s -> {
            lastQuery = s;
            scroll = 0;
        });
        addRenderableWidget(searchBox);
        if (!lastQuery.isEmpty()) {
            searchBox.setValue(lastQuery);
        }
    }

    private String query() {
        return searchBox != null ? searchBox.getValue() : "";
    }

    private StorageService.RecipeGroup selectedGroup() {
        if (selectedRecipeItem == null) return null;
        for (StorageService.RecipeGroup g : service.filteredRecipeGroups(query())) {
            if (g.result().getItem() == selectedRecipeItem) return g;
        }
        return null;
    }

    private StorageService.RecipeEntry selectedVariant() {
        StorageService.RecipeGroup g = selectedGroup();
        if (g == null || g.variants().isEmpty()) return null;
        return g.variants().get(Math.min(selectedVariant, g.variants().size() - 1));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor gg, int mouseX, int mouseY, float delta) {
        lastMouseX = mouseX;
        lastMouseY = mouseY;
        service.setHoveredContainer(null);
        gg.fill(left, top, left + panelW, top + panelH, 0xF012161C);
        gg.outline(left, top, panelW, panelH, 0xFF3E7CB8);
        gg.text(font, Component.literal("OMNI TERMINAL · 全息终端"), gridX, top + 8, 0xFF8FD3FF);

        ZoneStore.Zone az = service.activeZone();
        boolean global = globalView || az == null;
        drawTab(gg, tabItemsX, tabY, "物品", !craftTab && !containerTab);
        if (cfg.showCraftingTab) drawTab(gg, tabCraftX, tabY, "合成", craftTab && !global);
        drawTab(gg, containerTabX, tabY, "容器", containerTab && !craftTab);
        drawButton(gg, zoneBtnX, zoneBtnY, 72, 14, az == null ? "全局视图" : (global ? "视图:全局" : "视图:当前区"),
                inRect(mouseX, mouseY, zoneBtnX, zoneBtnY, 72, 14), az != null);
        drawButton(gg, manageBtnX, manageBtnY, 72, 14, "分区管理",
                inRect(mouseX, mouseY, manageBtnX, manageBtnY, 72, 14), true);

        gg.fill(gridX - 2, gridY - 2, gridX + gridW + 2, gridY + gridH + 2, 0xFF0B0E12);
        gg.outline(gridX - 2, gridY - 2, gridW + 4, gridH + 4, 0xFF2B4A6B);

        String q = query();
        boolean showCraft = craftTab && cfg.showCraftingTab && !global;
        boolean showContainers = containerTab && !showCraft;
        List<StorageService.ItemEntry> itemList = (showCraft || global || showContainers) ? List.of() : service.filteredItems(q);
        List<StorageService.GlobalItem> globalList = (global && !showCraft) ? service.globalItems(minecraft, q) : List.of();
        List<StorageService.GlobalItem> otherList = List.of();
        if (!showCraft && !global && !showContainers && itemList.isEmpty() && !q.trim().isEmpty()) {
            // 当前分区搜不到：列出其它分区里的匹配物品，点击加入队列并指引前往
            otherList = service.otherZoneItems(minecraft, q);
        }
        List<StorageService.RecipeGroup> groupList = showCraft ? service.filteredRecipeGroups(q) : List.of();
        BlockPos selContainer = service.selectedContainer();
        List<StorageService.ContainerEntry> containerList = (showContainers && selContainer == null) ? service.zoneContainers(minecraft) : List.of();
        List<ItemStack> containerItems = (showContainers && selContainer != null) ? service.containerContents(selContainer) : List.of();
        int total;
        if (showCraft) total = groupList.size();
        else if (showContainers) total = selContainer == null ? containerList.size() : containerItems.size();
        else if (global) total = globalList.size();
        else total = itemList.isEmpty() ? otherList.size() : itemList.size();
        if (noteBox != null) {
            noteBox.setVisible(showContainers && selContainer != null);
            if (showContainers && selContainer != null && !noteBox.isFocused()) {
                String note = StorageService.containerNote(minecraft, selContainer);
                if (!noteBox.getValue().equals(note)) noteBox.setValue(note);
            }
        }
        final List<StorageService.GlobalItem> shownOther = otherList;
        final List<StorageService.ContainerEntry> shownContainers = containerList;
        final List<ItemStack> shownContainerItems = containerItems;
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
            gg.fill(x, y, x + CELL, y + CELL, hover ? 0xFF2E4258 : 0xFF1B2430);
            gg.outline(x, y, CELL, CELL, 0xFF2A3644);
            if (showCraft) {
                StorageService.RecipeGroup g = groupList.get(idx);
                gg.item(g.result(), x + 1, y + 1);
                String c = countText(g.result().getCount());
                drawCount(gg, c, x, y);
                if (!g.variants().isEmpty() && !g.variants().get(0).craftable()) {
                    boolean any = false;
                    for (StorageService.RecipeEntry v : g.variants()) if (v.craftable()) { any = true; break; }
                    if (!any) gg.fill(x, y, x + CELL, y + CELL, 0x90000000);
                }
                if (selectedRecipeItem == g.result().getItem()) gg.outline(x, y, CELL, CELL, 0xFFFFD36E);
                if (g.favorite()) gg.text(font, "★", x + 1, y + 1, 0xFFFFD36E, true);
                if (hover) gg.setTooltipForNextFrame(font, g.result(), mouseX, mouseY);
            } else if (showContainers) {
                if (selContainer == null) {
                    StorageService.ContainerEntry ce = shownContainers.get(idx);
                    if (!ce.icon().isEmpty()) gg.item(ce.icon(), x + 1, y + 1);
                    String c = countText(ce.itemCount());
                    drawCount(gg, c, x, y);
                    if (hover) {
                        service.setHoveredContainer(ce.pos());
                        String noteLine = ce.note().isEmpty() ? "" : "\n备注: " + ce.note();
                        gg.setTooltipForNextFrame(Component.literal(ce.label() + noteLine + "\n位置: " + ce.pos().getX() + ", "
                                + ce.pos().getY() + ", " + ce.pos().getZ() + " · " + (int) ce.dist() + " 格\n"
                                + "物品 " + ce.itemCount() + " 个 / " + ce.slots() + " 格\n点击查看内容并在世界内高亮"), mouseX, mouseY);
                    }
                } else {
                    ItemStack st = shownContainerItems.get(idx);
                    gg.item(st, x + 1, y + 1);
                    String c = countText(st.getCount());
                    drawCount(gg, c, x, y);
                    if (hover) tooltipWithCount(gg, st, st.getCount(), mouseX, mouseY);
                }
            } else if (global || !shownOther.isEmpty()) {
                boolean gviewRow = global;
                StorageService.GlobalItem e = (gviewRow ? globalList : shownOther).get(idx);
                gg.item(e.icon(), x + 1, y + 1);
                if (!gviewRow) {
                    ZoneStore.Zone pz = ZoneStore.findById(e.primaryZoneId());
                    int zc = pz != null ? pz.color : 0x4A90D9;
                    gg.outline(x, y, CELL, CELL, 0xFF000000 | zc);
                }
                if (e.favorite()) gg.text(font, "★", x + 1, y + 1, 0xFFFFD36E, true);
                if (selectedKeys.contains(StorageService.favKey(e.icon()))) gg.outline(x, y, CELL, CELL, 0xFF6FE0FF);
                String c = countText(e.total());
                drawCount(gg, c, x, y);
                if (hover) {
                    try {
                        java.util.List<Component> lines = new java.util.ArrayList<>(
                                e.icon().getTooltipLines(net.minecraft.world.item.Item.TooltipContext.of(minecraft.level),
                                        minecraft.player, net.minecraft.world.item.TooltipFlag.NORMAL));
                        lines.add(Component.literal("数量: " + e.total()));
                        lines.addAll(countBreakdown(e.icon(), e.total()));
                        lines.addAll(StorageService.shulkerPreview(e.icon()));
                        lines.add(Component.literal(e.zones()));
                        lines.add(Component.literal(gviewRow ? "点击加入取物队列（到达该分区入口自动取出）"
                                : "不在当前分区 · 点击加入队列并指引前往"));
                        lines.add(Component.literal("Ctrl+左键 定位到所在容器"));
                        gg.setTooltipForNextFrame(font, lines, java.util.Optional.empty(), mouseX, mouseY);
                    } catch (Exception ex) {
                        gg.setTooltipForNextFrame(Component.literal(e.name().getString() + "\n数量: " + e.total()
                                + "\n" + e.zones()), mouseX, mouseY);
                    }
                }
            } else {
                StorageService.ItemEntry e = itemList.get(idx);
                gg.item(e.icon(), x + 1, y + 1);
                if (e.favorite()) gg.text(font, "★", x + 1, y + 1, 0xFFFFD36E, true);
                if (selectedKeys.contains(StorageService.favKey(e.icon()))) gg.outline(x, y, CELL, CELL, 0xFF6FE0FF);
                String c = countText(e.total());
                drawCount(gg, c, x, y);
                if (hover) tooltipWithCount(gg, e.icon(), e.total(), mouseX, mouseY);
            }
        }

        int trackX = gridX + gridW + 2;
        gg.fill(trackX, gridY, trackX + 3, gridY + gridH, 0xFF0B0E12);
        int thumbH = Math.max(10, gridH * rows / Math.max(rows, totalRows));
        int thumbY = gridY + (gridH - thumbH) * scroll / Math.max(1, maxScroll);
        gg.fill(trackX, thumbY, trackX + 3, thumbY + thumbH, 0xFF4A90D9);

        // 右侧信息列
        gg.text(font, Component.literal(showCraft ? "合成列表"
                : showContainers ? (service.selectedContainer() == null ? "容器列表" : "容器内容")
                : (global ? "全局列表" : "物品列表")), infoX, gridY, 0xFF9CDCFE);
        gg.text(font, Component.literal("共 " + total + " 项"), infoX, gridY + 12, 0xFFB0B8C4);
        drawButton(gg, sortBtnX, sortBtnY, 76, 12, sortLabel(),
                inRect(mouseX, mouseY, sortBtnX, sortBtnY, 76, 12), true);
        gg.text(font, Component.literal(trim(service.status(), INFO_W)), infoX, gridY + 28, 0xFFE6C07B);
        gg.text(font, Component.literal(service.isQuickShulker() ? "快捷潜影盒: 已安装" : "快捷潜影盒: 未安装"),
                infoX, gridY + 46, service.isQuickShulker() ? 0xFF7FD17F : 0xFF888888);
        gg.text(font, Component.literal(service.hasCraftingTable() ? "工作台: 附近有" : "工作台: 附近无"),
                infoX, gridY + 58, service.hasCraftingTable() ? 0xFF7FD17F : 0xFF888888);

        if (showCraft) {
            renderCraftInfo(gg, mouseX, mouseY);
        } else if (!global && !showContainers && cfg.showInventory) {
            gg.text(font, Component.literal("背包操作"), infoX, gridY + 76, 0xFF9CDCFE);
            gg.text(font, Component.literal("左键 拾起 / 放下"), infoX, gridY + 88, 0xFFB0B8C4);
            gg.text(font, Component.literal("右键 半组 / 放 1 个"), infoX, gridY + 100, 0xFFB0B8C4);
            gg.text(font, Component.literal("Shift 存入这一组"), infoX, gridY + 112, 0xFFB0B8C4);
            gg.text(font, Component.literal("持物Shift同类=存全部"), infoX, gridY + 124, 0xFFB0B8C4);
            gg.text(font, Component.literal("悬停 R/U 看 JEI"), infoX, gridY + 136, 0xFFB0B8C4);
            long[] space = service.containerFreeSpace();
            gg.text(font, Component.literal("容器剩余: " + space[0] + " 格"), infoX, gridY + 154, 0xFF9CDCFE);
            gg.text(font, Component.literal(trim("可再存: " + space[1] + " 个", INFO_W)), infoX, gridY + 166, 0xFF9CDCFE);
        }

        if (showContainers) {
            if (selContainer == null) {
                gg.text(font, Component.literal("共 " + total + " 个容器"), infoX, gridY + 76, 0xFFB0B8C4);
                if (total == 0) {
                    gg.text(font, Component.literal("还没有容器数据"), infoX, gridY + 88, 0xFFB0B8C4);
                    gg.text(font, Component.literal("点右下「重新扫描」"), infoX, gridY + 100, 0xFFB0B8C4);
                } else {
                    gg.text(font, Component.literal("点击容器查看内容"), infoX, gridY + 88, 0xFFB0B8C4);
                    gg.text(font, Component.literal("并高亮它的位置"), infoX, gridY + 100, 0xFFB0B8C4);
                }
            } else {
                gg.text(font, Component.literal("位置 (" + selContainer.getX() + "," + selContainer.getY() + ","
                        + selContainer.getZ() + ")"), infoX, gridY + 76, 0xFFB0B8C4);
                gg.text(font, Component.literal("左键 拿到鼠标"), infoX, gridY + 90, 0xFFB0B8C4);
                gg.text(font, Component.literal("Shift 整组进背包"), infoX, gridY + 102, 0xFFB0B8C4);
                gg.text(font, Component.literal("右键 1 个 · 中键 收藏"), infoX, gridY + 114, 0xFFB0B8C4);
                gg.text(font, Component.literal("容器备注（回车保存）"), infoX, gridY + 130, 0xFF9CDCFE);
                drawButton(gg, infoX, gridY + 160, 96, 14, "返回容器列表",
                        inRect(mouseX, mouseY, infoX, gridY + 160, 96, 14), true);
            }
        } else if (global) {
            gg.text(font, Component.literal(az == null ? "未在分区内" : "全局视图（只读）"), infoX, gridY + 76, 0xFF9CDCFE);
            gg.text(font, Component.literal("点击物品加入队列"), infoX, gridY + 88, 0xFFB0B8C4);
            gg.text(font, Component.literal("到该分区入口自动取出"), infoX, gridY + 100, 0xFFB0B8C4);
            int qn = 0;
            for (ZoneStore.Zone zz : ZoneStore.zonesFor(minecraft)) qn += zz.queue.size();
            gg.text(font, Component.literal("待取队列: " + qn), infoX, gridY + 118, 0xFFE6C07B);
        }
        boolean hoverRefresh = inRect(mouseX, mouseY, refreshX, refreshY, 76, 14);
        drawButton(gg, refreshX, refreshY, 76, 14, "重新扫描", hoverRefresh, true);
        drawButton(gg, histBtnX, histBtnY, 68, 14, "记录", inRect(mouseX, mouseY, histBtnX, histBtnY, 68, 14), true);
        if (!selectedKeys.isEmpty() && !showCraft && !showContainers) {
            drawButton(gg, takeSelX, takeSelY, 96, 14, "拿取所选(" + selectedKeys.size() + ")",
                    inRect(mouseX, mouseY, takeSelX, takeSelY, 96, 14), true);
        }
        if (!showCraft && !showContainers) {
            if (cfg.showInventory) {
                drawButton(gg, depositAllX, depositAllY, 96, 14, "存入背包全部",
                        inRect(mouseX, mouseY, depositAllX, depositAllY, 96, 14), true);
            }
            drawButton(gg, organizeX, organizeY, 50, 14, "整理背包",
                    inRect(mouseX, mouseY, organizeX, organizeY, 50, 14), true);
        }
        int qcount = 0;
        for (ZoneStore.Zone qz : ZoneStore.zonesFor(minecraft)) qcount += qz.queue.size();
        if (qcount > 0) {
            drawButton(gg, queueBtnX, queueBtnY, 100, 14, "清空队列(" + qcount + ")",
                    inRect(mouseX, mouseY, queueBtnX, queueBtnY, 100, 14), true);
        }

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

        String help = showCraft
                ? "合成: 点配方选择 · 中键收藏 · 切换配方/切材料 · 点材料图标设变种 · 点材料看缺料来源"
                : showContainers
                ? "容器: 点容器查看内容并高亮 · 内容里左键拿一组 · Shift 整组进背包 · 右键 1 个"
                : (global
                ? "全局视图: 左键 加入队列 · 右键 1 个 · Shift 全部 · 中键 收藏 · Ctrl 多选 · / 搜索"
                : "物品: 左键 拿到鼠标 · 右键 1 个 · Shift 整组进背包 · 中键 收藏 · Ctrl 多选 · / 搜索");
        gg.text(font, Component.literal(help), gridX, top + panelH - 13, 0xFF8A96A8);

        super.extractRenderState(gg, mouseX, mouseY, delta);

        // 鼠标上的物品（像原版背包一样）
        if (minecraft != null && minecraft.player != null) {
            ItemStack carried = minecraft.player.inventoryMenu.getCarried();
            if (!carried.isEmpty()) {
                gg.item(carried, mouseX - 8, mouseY - 8);
                if (carried.getCount() > 1) {
                    String c = countText(carried.getCount());
                    gg.text(font, c, mouseX + 6 - font.width(c) + 2, mouseY + 6, 0xFFFFFFFF, true);
                }
            }
        }
    }

    private record CraftGroup(List<Holder<Item>> opts, int need) {}

    private static List<CraftGroup> craftGroups(StorageService.RecipeEntry variant) {
        List<CraftGroup> groups = new ArrayList<>();
        for (Ingredient ing : variant.requirements()) {
            List<Holder<Item>> opts = ing.items().toList();
            if (opts.isEmpty()) continue;
            int found = -1;
            for (int i = 0; i < groups.size(); i++) {
                if (sameOptions(groups.get(i).opts(), opts)) {
                    found = i;
                    break;
                }
            }
            if (found >= 0) groups.set(found, new CraftGroup(groups.get(found).opts(), groups.get(found).need() + 1));
            else groups.add(new CraftGroup(opts, 1));
        }
        return groups;
    }

    private void renderCraftInfo(GuiGraphicsExtractor gg, int mouseX, int mouseY) {
        StorageService.RecipeGroup g = selectedGroup();
        if (g == null) {
            gg.text(font, Component.literal("点击左侧配方选择"), infoX, gridY + 84, 0xFFB0B8C4);
            return;
        }
        StorageService.RecipeEntry variant = selectedVariant();
        if (variant == null) return;
        gg.text(font, Component.literal(trim(g.result().getHoverName().getString(), INFO_W)), infoX, gridY + 76, 0xFFFFFFFF);
        gg.text(font, Component.literal("配方 " + (Math.min(selectedVariant, g.variants().size() - 1) + 1) + "/" + g.variants().size()),
                infoX, gridY + 90, 0xFF9CDCFE);
        Map<Item, Long> have = service.availableItems(minecraft);
        List<CraftGroup> groups = craftGroups(variant);
        CraftGroup multiGroup = null;
        for (CraftGroup grp : groups) {
            if (grp.opts().size() > 1) {
                multiGroup = grp;
                break;
            }
        }
        if (g.variants().size() > 1) {
            drawButton(gg, switchX, switchY, 64, 13, "切换配方", inRect(mouseX, mouseY, switchX, switchY, 64, 13), true);
        } else if (multiGroup != null) {
            drawButton(gg, switchX, switchY, 64, 13, "切材料", inRect(mouseX, mouseY, switchX, switchY, 64, 13), true);
        }
        int ix = infoX;
        int shown = 0;
        for (int i = 0; i < groups.size() && shown < 8; i++) {
            CraftGroup grp = groups.get(i);
            List<Holder<Item>> ord = CraftPrefs.ordered(grp.opts());
            long hv = 0;
            for (Holder<Item> h : ord) hv += have.getOrDefault(h.value(), 0L);
            ItemStack icon = ord.isEmpty() ? new ItemStack(grp.opts().get(0).value()) : pickIcon(ord, have);
            int iy = gridY + 104;
            gg.fill(ix, iy, ix + CELL, iy + CELL, 0xFF1B2430);
            gg.outline(ix, iy, CELL, CELL, 0xFF2A3644);
            gg.item(icon, ix + 1, iy + 1);
            String c = countText(grp.need());
            drawCount(gg, c, ix, iy);
            if (inRect(mouseX, mouseY, ix, iy, CELL, CELL)) {
                StringBuilder sb = new StringBuilder("需要 ").append(grp.need()).append("，已有 ").append(hv).append("；可用: ");
                int n = 0;
                for (Holder<Item> h : ord) {
                    if (n >= 6) {
                        sb.append("…");
                        break;
                    }
                    if (n > 0) sb.append("、");
                    sb.append(new ItemStack(h.value()).getHoverName().getString())
                            .append("(").append(have.getOrDefault(h.value(), 0L)).append(")");
                    n++;
                }
                if (ord.isEmpty()) sb.append("全部禁用");
                int disabled = grp.opts().size() - ord.size();
                if (disabled > 0 && !ord.isEmpty()) sb.append("（已禁用 ").append(disabled).append(" 种）");
                sb.append("\n点击设置优先/禁用");
                gg.setTooltipForNextFrame(Component.literal(sb.toString()), mouseX, mouseY);
            }
            ix += CELL;
            shown++;
        }
        int line = 0;
        for (int i = 0; i < groups.size() && line < 3; i++) {
            CraftGroup grp = groups.get(i);
            List<Holder<Item>> ord = CraftPrefs.ordered(grp.opts());
            long hv = 0;
            for (Holder<Item> h : ord) hv += have.getOrDefault(h.value(), 0L);
            String name;
            if (ord.isEmpty()) {
                name = "材料全部禁用";
            } else {
                ItemStack icon = pickIcon(ord, have);
                name = trim(icon.getHoverName().getString(), 56);
                if (ord.size() > 1) name = name + "等" + ord.size() + "种";
            }
            String txt = name + " 需" + grp.need() + " 有" + hv;
            gg.text(font, Component.literal(trim(txt, INFO_W)), infoX, gridY + 122 + line * 10,
                    hv >= grp.need() ? 0xFF7FD17F : 0xFFD17F7F);
            line++;
        }
        OmniConfig cc = OmniConfig.get();
        drawButton(gg, craftOnlyX, craftOnlyY, 52, 13, cc.craftableOnly ? "可做:开" : "可做:关",
                inRect(mouseX, mouseY, craftOnlyX, craftOnlyY, 52, 13), true);
        if (cc.showCraftableCount) {
            int maxCraft = service.maxCraftable(minecraft, variant);
            gg.text(font, Component.literal(trim("可合成 " + maxCraft + " 次", 94)), infoX + 56, showCraftableY + 2,
                    maxCraft > 0 ? 0xFF7FD17F : 0xFFD17F7F);
        }
        if (!variant.craftable()) {
            // 缺料提示：差多少、其它分区哪里有；"补料"按钮把缺的材料从其它分区排队取来
            String hint = missingHint(variant, have, groups);
            if (!hint.isEmpty()) {
                drawButton(gg, restockX, restockY, 40, 14, "补料", inRect(mouseX, mouseY, restockX, restockY, 40, 14), true);
                gg.text(font, Component.literal(trim(hint, 104)), infoX + 44, restockY + 3, 0xFFE6C07B);
            }
        }
        gg.text(font, Component.literal("数量"), infoX, craftQtyY + 3, 0xFFB0B8C4);
        drawButton(gg, craftQtyMinusX, craftQtyY, 14, 14, "-", inRect(mouseX, mouseY, craftQtyMinusX, craftQtyY, 14, 14), true);
        gg.centeredText(font, Component.literal(countText(Math.max(1, cc.craftAmount))), infoX + 64, craftQtyY + 3, 0xFFFFFFFF);
        drawButton(gg, craftQtyPlusX, craftQtyY, 14, 14, "+", inRect(mouseX, mouseY, craftQtyPlusX, craftQtyY, 14, 14), true);
        drawButton(gg, craftModeX, craftQtyY, 34, 14, cc.craftAmountByItems ? "个" : "次",
                inRect(mouseX, mouseY, craftModeX, craftQtyY, 34, 14), true);
        drawButton(gg, craftOnceX, craftOnceY, 66, 14, "合成",
                inRect(mouseX, mouseY, craftOnceX, craftOnceY, 66, 14), variant.craftable());
        drawButton(gg, craftAllX, craftOnceY, 80, 14, "全部(64)",
                inRect(mouseX, mouseY, craftAllX, craftOnceY, 80, 14), variant.craftable());
        boolean toContainer = cc.craftOutputToContainer;
        drawButton(gg, outputX, outputY, 130, 14, toContainer ? "成品 → 容器" : "成品 → 背包",
                inRect(mouseX, mouseY, outputX, outputY, 130, 14), true);
    }

    /** 合成缺料提示：差几个 + 其它分区哪里有多少。 */
    private String missingHint(StorageService.RecipeEntry variant, Map<Item, Long> have, List<CraftGroup> groups) {
        for (CraftGroup grp : groups) {
            List<Holder<Item>> ord = CraftPrefs.ordered(grp.opts());
            long hv = 0;
            for (Holder<Item> h : ord) hv += have.getOrDefault(h.value(), 0L);
            if (hv >= grp.need()) continue;
            long missing = grp.need() - hv;
            String name = ord.isEmpty() ? "材料(全部禁用)" : new ItemStack(ord.get(0).value()).getHoverName().getString();
            StringBuilder sb = new StringBuilder("缺 " + missing + " 个 " + name);
            for (Holder<Item> h : grp.opts()) {
                String where = service.whereInOtherZones(minecraft, h.value());
                if (!where.isEmpty()) {
                    sb.append("（").append(where).append("）");
                    break;
                }
            }
            return sb.toString();
        }
        return "";
    }

    private static boolean sameOptions(List<Holder<Item>> a, List<Holder<Item>> b) {
        if (a.size() != b.size()) return false;
        for (Holder<Item> x : a) {
            boolean ok = false;
            for (Holder<Item> y : b) {
                if (x.value() == y.value()) {
                    ok = true;
                    break;
                }
            }
            if (!ok) return false;
        }
        return true;
    }

    private static ItemStack pickIcon(List<Holder<Item>> opts, Map<Item, Long> have) {
        for (Holder<Item> h : opts) {
            if (have.getOrDefault(h.value(), 0L) > 0) return new ItemStack(h.value());
        }
        return new ItemStack(opts.get(0).value());
    }

    private void drawButton(GuiGraphicsExtractor gg, int x, int y, int w, int h, String label, boolean hover, boolean enabled) {
        int bg = !enabled ? 0xFF141A20 : (hover ? 0xFF2A5A8C : 0xFF1B3550);
        int border = enabled ? 0xFF4A90D9 : 0xFF2A3644;
        gg.fill(x, y, x + w, y + h, bg);
        gg.outline(x, y, w, h, border);
        gg.centeredText(font, Component.literal(label), x + w / 2, y + (h - 8) / 2, enabled ? 0xFFFFFFFF : 0xFF6A7480);
    }

    private void drawSlot(GuiGraphicsExtractor gg, ItemStack stack, int x, int y, int mouseX, int mouseY) {
        boolean hover = mouseX >= x && mouseX < x + CELL && mouseY >= y && mouseY < y + CELL;
        gg.fill(x, y, x + CELL, y + CELL, hover ? 0xFF2E4258 : 0xFF1B2430);
        gg.outline(x, y, CELL, CELL, 0xFF2A3644);
        if (!stack.isEmpty()) {
            gg.item(stack, x + 1, y + 1);
            if (stack.getCount() > 1) {
                String c = countText(stack.getCount());
                drawCount(gg, c, x, y);
            }
            if (hover) gg.setTooltipForNextFrame(font, stack, mouseX, mouseY);
        }
    }

    private void drawTab(GuiGraphicsExtractor gg, int x, int y, String label, boolean active) {
        gg.fill(x, y, x + 42, y + 14, active ? 0xFF2A5A8C : 0xFF16222E);
        gg.outline(x, y, 42, 14, active ? 0xFF6FB6FF : 0xFF2B4A6B);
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

    /** 在格子右下角绘制数量：文字宽度超过格子时自动缩小，避免与图标/相邻格子重叠。 */
    private void drawCount(GuiGraphicsExtractor gg, String c, int x, int y) {
        int w = font.width(c);
        int maxW = CELL - 2;
        if (w <= maxW) {
            gg.text(font, c, x + CELL - 1 - w, y + CELL - 9, 0xFFFFFFFF, true);
            return;
        }
        float s = maxW / (float) w;
        org.joml.Matrix3x2fStack pose = gg.pose();
        pose.pushMatrix();
        pose.translate(x + CELL - 1 - w * s, y + CELL - 1 - 8f * s);
        pose.scale(s, s);
        gg.text(font, c, 0, 0, 0xFFFFFFFF, true);
        pose.popMatrix();
    }

    private static String countText(long n) {
        if (n < 1000L) return Long.toString(n);
        if (n < 1_000_000L) return shortNumber(n / 1000.0, "K", n < 10_000L ? 1 : 0);
        if (n < 1_000_000_000L) return shortNumber(n / 1_000_000.0, "M", n < 10_000_000L ? 1 : 0);
        return shortNumber(n / 1_000_000_000.0, "G", 1);
    }

    private static String shortNumber(double v, String suffix, int decimals) {
        if (decimals > 0) {
            String x = String.format(java.util.Locale.ROOT, "%.1f", v);
            if (x.endsWith(".0")) x = x.substring(0, x.length() - 2);
            return x + suffix;
        }
        return ((long) v) + suffix;
    }

    /** 把物品数量换算成"组"与"潜影盒"（按该物品最大堆叠数与潜影盒 27 格计算）。 */
    private static java.util.List<Component> countBreakdown(ItemStack icon, long n) {
        java.util.List<Component> out = new java.util.ArrayList<>();
        long perStack = Math.max(1, icon.getMaxStackSize());
        long fullStacks = n / perStack;
        long rem = n % perStack;
        if (fullStacks > 0) {
            String stackLine = "= " + fullStacks + " 组" + (rem > 0 ? " + " + rem + " 个" : "")
                    + (perStack != 64 ? "（每组 " + perStack + "）" : "");
            out.add(Component.literal(stackLine));
        }
        if (fullStacks >= 27) {
            long boxes = fullStacks / 27;
            long restStacks = fullStacks % 27;
            String boxLine = "≈ " + boxes + " 个潜影盒" + (restStacks > 0 ? " + " + restStacks + " 组" : "")
                    + (rem > 0 ? " + " + rem + " 个" : "")
                    + (perStack != 64 ? "（每盒 " + (27 * perStack) + " 个）" : "");
            out.add(Component.literal(boxLine));
        }
        return out;
    }

    /** 物品悬浮提示：保留原版物品提示行，最后追加精确数量及换算（组 / 潜影盒）。 */
    private void tooltipWithCount(GuiGraphicsExtractor gg, ItemStack icon, long exact, int mouseX, int mouseY) {
        try {
            if (minecraft != null && minecraft.level != null) {
                java.util.List<Component> lines = new java.util.ArrayList<>(
                        icon.getTooltipLines(net.minecraft.world.item.Item.TooltipContext.of(minecraft.level),
                                minecraft.player, net.minecraft.world.item.TooltipFlag.NORMAL));
                lines.add(Component.literal("数量: " + exact));
                lines.addAll(countBreakdown(icon, exact));
                lines.addAll(StorageService.shulkerPreview(icon));
                gg.setTooltipForNextFrame(font, lines, java.util.Optional.empty(), mouseX, mouseY);
                return;
            }
        } catch (Exception ignored) {
        }
        gg.setTooltipForNextFrame(Component.literal(icon.getHoverName().getString() + "\n数量: " + exact), mouseX, mouseY);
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
        boolean carrying = service.isCarrying(minecraft);
        if (noteBox != null && noteBox.isFocused()
                && !inRect(mx, my, noteBox.getX(), noteBox.getY(), noteBox.getWidth(), noteBox.getHeight())) {
            // 点别处时保存备注
            StorageService.setContainerNote(minecraft, service.selectedContainer(), noteBox.getValue());
            setFocused(null);
        }

        if (inRect(mx, my, tabItemsX, tabY, 42, 14)) {
            craftTab = false;
            containerTab = false;
            scroll = 0;
            OmniConfig.get().lastTab = 0;
            OmniConfig.save();
            return true;
        }
        if (cfg.showCraftingTab && inRect(mx, my, tabCraftX, tabY, 42, 14)) {
            craftTab = true;
            containerTab = false;
            scroll = 0;
            OmniConfig.get().lastTab = 1;
            OmniConfig.save();
            return true;
        }
        if (inRect(mx, my, containerTabX, tabY, 42, 14)) {
            if (containerTab && service.selectedContainer() != null) {
                service.selectContainer(null);
            }
            containerTab = true;
            craftTab = false;
            scroll = 0;
            OmniConfig.get().lastTab = 2;
            OmniConfig.save();
            return true;
        }
        if (cfg.showCraftingTab && craftTab && !(globalView || service.activeZone() == null)
                && inRect(mx, my, craftOnlyX, craftOnlyY, 56, 14)) {
            OmniConfig c0 = OmniConfig.get();
            c0.craftableOnly = !c0.craftableOnly;
            OmniConfig.save();
            return true;
        }
        if (inRect(mx, my, zoneBtnX, zoneBtnY, 72, 14)) {
            if (service.activeZone() != null) globalView = !globalView;
            return true;
        }
        if (inRect(mx, my, sortBtnX, sortBtnY, 76, 12)) {
            OmniConfig c0 = OmniConfig.get();
            c0.sortMode = (c0.sortMode + 1) % 3;
            OmniConfig.save();
            scroll = 0;
            return true;
        }
        if (inRect(mx, my, manageBtnX, manageBtnY, 72, 14)) {
            openingChild = true;
            minecraft.setScreen(new ZoneScreen(this));
            return true;
        }
        if (inRect(mx, my, histBtnX, histBtnY, 68, 14)) {
            openingChild = true;
            minecraft.setScreen(new HistoryScreen(this));
            return true;
        }
        if (!selectedKeys.isEmpty() && inRect(mx, my, takeSelX, takeSelY, 96, 14)) {
            List<String> keys = new ArrayList<>(selectedKeys);
            selectedKeys.clear();
            for (String key : keys) {
                for (StorageService.ItemEntry e : service.filteredItems("")) {
                    if (StorageService.favKey(e.icon()).equals(key)) {
                        ItemStack ref = e.icon().copy();
                        pendingActions.add(() -> service.requestTake(minecraft, ref, ref.getMaxStackSize(), false));
                        break;
                    }
                }
            }
            return true;
        }
        if (inRect(mx, my, queueBtnX, queueBtnY, 100, 14)) {
            int qcount = 0;
            for (ZoneStore.Zone qz : ZoneStore.zonesFor(minecraft)) qcount += qz.queue.size();
            if (qcount > 0) service.clearQueues(minecraft);
            return true;
        }
        if (!(craftTab && cfg.showCraftingTab) && !containerTab && inRect(mx, my, organizeX, organizeY, 50, 14)) {
            service.organizeInventory(minecraft);
            return true;
        }
        if (cfg.showInventory && !(craftTab && cfg.showCraftingTab) && !containerTab
                && inRect(mx, my, depositAllX, depositAllY, 96, 14)) {
            if (minecraft != null && minecraft.player != null) {
                for (int i = 0; i < 36; i++) {
                    ItemStack st = minecraft.player.getInventory().getItem(i);
                    if (!st.isEmpty()) {
                        int slot = i;
                        ItemStack ref = st.copy();
                        pendingActions.add(() -> service.requestDeposit(minecraft, slot, ref, ref.getCount(), false));
                    }
                }
            }
            return true;
        }
        if (containerTab && service.selectedContainer() != null && inRect(mx, my, infoX, gridY + 160, 96, 14)) {
            service.selectContainer(null);
            scroll = 0;
            return true;
        }
        if (inRect(mx, my, refreshX, refreshY, 76, 14)) {
            if (service.mode() == StorageService.Mode.IDLE) service.forceRescan(minecraft);
            return true;
        }
        if (craftTab && cfg.showCraftingTab) {
            StorageService.RecipeEntry variant = selectedVariant();
            if (inRect(mx, my, craftQtyMinusX, craftQtyY, 14, 14)) {
                OmniConfig c0 = OmniConfig.get();
                c0.craftAmount = Math.max(1, c0.craftAmount - (shift ? 10 : 1));
                OmniConfig.save();
                return true;
            }
            if (inRect(mx, my, craftQtyPlusX, craftQtyY, 14, 14)) {
                OmniConfig c0 = OmniConfig.get();
                c0.craftAmount = Math.min(9999, c0.craftAmount + (shift ? 10 : 1));
                OmniConfig.save();
                return true;
            }
            if (inRect(mx, my, craftModeX, craftQtyY, 34, 14)) {
                OmniConfig c0 = OmniConfig.get();
                c0.craftAmountByItems = !c0.craftAmountByItems;
                OmniConfig.save();
                return true;
            }
            if (variant != null && !variant.craftable() && inRect(mx, my, restockX, restockY, 40, 14)) {
                Map<Item, Long> have = service.availableItems(minecraft);
                for (CraftGroup grp : craftGroups(variant)) {
                    List<Holder<Item>> ord = CraftPrefs.ordered(grp.opts());
                    long hv = 0;
                    for (Holder<Item> h : ord) hv += have.getOrDefault(h.value(), 0L);
                    if (hv >= grp.need()) continue;
                    int missing = (int) Math.min(Integer.MAX_VALUE, grp.need() - hv);
                    for (Holder<Item> h : grp.opts()) {
                        if (!service.whereInOtherZones(minecraft, h.value()).isEmpty()) {
                            service.queueItemFromOtherZones(minecraft, h.value(), missing);
                            break;
                        }
                    }
                }
                return true;
            }
            if (variant != null) {
                if (inRect(mx, my, craftOnceX, craftOnceY, 66, 14)) {
                    OmniConfig c0 = OmniConfig.get();
                    service.requestCraftAmount(minecraft, variant, c0.craftAmount, c0.craftAmountByItems);
                    return true;
                }
                if (inRect(mx, my, craftAllX, craftOnceY, 80, 14)) {
                    service.requestCraft(minecraft, variant, true);
                    return true;
                }
            }
            if (inRect(mx, my, outputX, outputY, 130, 14)) {
                OmniConfig c = OmniConfig.get();
                c.craftOutputToContainer = !c.craftOutputToContainer;
                OmniConfig.save();
                return true;
            }
            StorageService.RecipeGroup g = selectedGroup();
            boolean switchHit = inRect(mx, my, switchX, switchY, 64, 13)
                    || (g != null && my >= gridY + 86 && my < gridY + 102 && mx >= infoX && mx < infoX + 84);
            if (g != null && switchHit) {
                if (g.variants().size() > 1) {
                    selectedVariant = (selectedVariant + 1) % g.variants().size();
                    return true;
                }
                if (variant != null) {
                    List<CraftGroup> groups = craftGroups(variant);
                    for (CraftGroup grp : groups) {
                        if (grp.opts().size() > 1) {
                            openIngredientEditor(grp.opts());
                            return true;
                        }
                    }
                }
            }
            if (variant != null && my >= gridY + 104 && my < gridY + 104 + CELL
                    && mx >= infoX && mx < infoX + 8 * CELL) {
                List<CraftGroup> groups = craftGroups(variant);
                int gi = (int) ((mx - infoX) / CELL);
                if (gi >= 0 && gi < groups.size()) {
                    openIngredientEditor(groups.get(gi).opts());
                    return true;
                }
            }
        }
        if (mx >= gridX && mx < gridX + gridW && my >= gridY && my < gridY + gridH) {
            int col = (int) Math.floor((mx - gridX) / CELL);
            int row = (int) Math.floor((my - gridY) / CELL);
            int idx = scroll * cols + row * cols + col;
            setFocused(null);
            dragging = true;
            dragShift = shift;
            lastDragKey = -1;
            boolean gview = globalView || service.activeZone() == null;
            boolean ctrl = event.hasControlDown();
            boolean showContainers = containerTab && !(craftTab && cfg.showCraftingTab);
            if (showContainers) {
                if (service.selectedContainer() == null) {
                    List<StorageService.ContainerEntry> clist = service.zoneContainers(minecraft);
                    if (idx < clist.size()) {
                        service.selectContainer(clist.get(idx).pos());
                        scroll = 0;
                    }
                } else {
                    List<ItemStack> citems = service.containerContents(service.selectedContainer());
                    if (idx < citems.size()) {
                        ItemStack ref = citems.get(idx).copy();
                        if (button == 2) {
                            service.toggleFavorite(ref);
                        } else if (shift) {
                            service.requestTakeFrom(minecraft, service.selectedContainer(), ref, ref.getCount(), false);
                        } else {
                            service.requestTakeFrom(minecraft, service.selectedContainer(), ref, button == 1 ? 1 : ref.getCount(), false);
                        }
                    }
                }
                return true;
            }
            if (craftTab && cfg.showCraftingTab && !gview) {
                List<StorageService.RecipeGroup> list = service.filteredRecipeGroups(query());
                if (idx < list.size()) {
                    if (button == 2) {
                        service.toggleRecipeFavorite(list.get(idx).result());
                    } else {
                        selectedRecipeItem = list.get(idx).result().getItem();
                        selectedVariant = 0;
                    }
                }
            } else if (gview) {
                List<StorageService.GlobalItem> list = service.globalItems(minecraft, query());
                if (idx < list.size()) {
                    StorageService.GlobalItem g = list.get(idx);
                    ItemStack ref = g.icon();
                    if (button == 2) {
                        service.toggleFavorite(ref);
                        return true;
                    }
                    if (ctrl) {
                        ZoneStore.Zone az2 = service.activeZone();
                        boolean sameZone = (az2 == null && "current".equals(g.primaryZoneId()))
                                || (az2 != null && az2.id.equals(g.primaryZoneId()));
                        if (!sameZone) {
                            service.setLocate(ZoneStore.findById(g.primaryZoneId()), ref);
                        } else {
                            String key = StorageService.favKey(ref);
                            if (!selectedKeys.remove(key)) selectedKeys.add(key);
                        }
                        return true;
                    }
                    ZoneStore.Zone az = service.activeZone();
                    if ((az == null && "current".equals(g.primaryZoneId())) || (az != null && az.id.equals(g.primaryZoneId()))) {
                        if (shift) {
                            service.requestTake(minecraft, ref, ref.getMaxStackSize(), false);
                        } else {
                            service.requestTakeToCursor(minecraft, ref, button == 1 ? 1 : ref.getMaxStackSize(), false);
                        }
                    } else {
                        ZoneStore.Zone tz = ZoneStore.findById(g.primaryZoneId());
                        int amount = shift ? 0 : (button == 1 ? 1 : ref.getMaxStackSize());
                        service.queueTake(minecraft, tz, ref, amount, shift);
                    }
                }
            } else {
                List<StorageService.ItemEntry> list = service.filteredItems(query());
                if (list.isEmpty() && !query().trim().isEmpty()) {
                    List<StorageService.GlobalItem> olist = service.otherZoneItems(minecraft, query());
                    if (idx < olist.size()) {
                        StorageService.GlobalItem g = olist.get(idx);
                        ZoneStore.Zone tz = ZoneStore.findById(g.primaryZoneId());
                        int amount = shift ? 0 : (button == 1 ? 1 : g.icon().getMaxStackSize());
                        service.queueTake(minecraft, tz, g.icon(), amount, shift);
                    }
                } else if (idx < list.size()) {
                    ItemStack ref = list.get(idx).icon();
                    if (button == 2) {
                        service.toggleFavorite(ref);
                        return true;
                    }
                    if (ctrl) {
                        String key = StorageService.favKey(ref);
                        if (!selectedKeys.remove(key)) selectedKeys.add(key);
                        return true;
                    }
                    if (shift) {
                        service.requestTake(minecraft, ref, ref.getMaxStackSize(), false);
                    } else {
                        service.requestTakeToCursor(minecraft, ref, button == 1 ? 1 : ref.getMaxStackSize(), false);
                    }
                }
            }
            return true;
        }
        int invIdx = inventoryIndexAt(mx, my);
        if (invIdx >= 0 && minecraft != null && minecraft.player != null) {
            dragging = true;
            dragShift = shift;
            dragButton = button;
            lastDragKey = -1;
            dragSlots.clear();
            if (carrying) {
                ItemStack held = service.carried(minecraft);
                ItemStack target = minecraft.player.getInventory().getItem(invIdx);
                if (shift && !target.isEmpty() && ItemStack.isSameItemSameComponents(held, target)) {
                    // 手持物品 + Shift + 点击同物品槽位：把手上和背包里所有同类物品一次性存入附近容器
                    ItemStack ref = target.copy();
                    service.returnCarriedToInventory(minecraft);
                    service.requestDeposit(minecraft, invIdx, ref, Integer.MAX_VALUE, true);
                } else {
                    service.cursorClick(minecraft, invIdx, button == 1 ? 1 : 0);
                }
            } else if (shift) {
                ItemStack st = minecraft.player.getInventory().getItem(invIdx);
                if (!st.isEmpty()) service.requestDeposit(minecraft, invIdx, st, st.getCount(), false);
            } else {
                service.cursorClick(minecraft, invIdx, button == 1 ? 1 : 0);
            }
            setFocused(null);
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (!dragging || minecraft == null || minecraft.player == null) {
            return super.mouseDragged(event, dragX, dragY);
        }
        double mx = event.x();
        double my = event.y();
        boolean shift = event.hasShiftDown() || dragShift;
        int invIdx = inventoryIndexAt(mx, my);
        if (invIdx >= 0) {
            int key = 0x10000 + invIdx;
            if (key != lastDragKey) {
                lastDragKey = key;
                if (shift && !service.isCarrying(minecraft)) {
                    ItemStack st = minecraft.player.getInventory().getItem(invIdx);
                    if (!st.isEmpty()) {
                        int slot = invIdx;
                        pendingActions.add(() -> depositSlot(slot));
                    }
                } else if (service.isCarrying(minecraft)) {
                    if (!dragSlots.contains(invIdx)) dragSlots.add(invIdx);
                }
            }
            return true;
        }
        if (mx >= gridX && mx < gridX + gridW && my >= gridY && my < gridY + gridH) {
            int col = (int) Math.floor((mx - gridX) / CELL);
            int row = (int) Math.floor((my - gridY) / CELL);
            int idx = scroll * cols + row * cols + col;
            if (idx != lastDragKey) {
                lastDragKey = idx;
                boolean showCraft = craftTab && cfg.showCraftingTab;
                if (shift && !showCraft && !containerTab && !(globalView || service.activeZone() == null)) {
                    List<StorageService.ItemEntry> list = service.filteredItems(query());
                    if (idx < list.size()) {
                        ItemStack ref = list.get(idx).icon().copy();
                        int amount = ref.getMaxStackSize();
                        pendingActions.add(() -> service.requestTake(minecraft, ref, amount, false));
                    }
                }
            }
            return true;
        }
        lastDragKey = -1;
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (dragging && !dragSlots.isEmpty() && minecraft != null && minecraft.player != null
                && service.isCarrying(minecraft)) {
            distributeDrag(minecraft, dragButton);
        }
        dragSlots.clear();
        dragging = false;
        lastDragKey = -1;
        return super.mouseReleased(event);
    }

    /** 原版风格拖放：右键每个滑过的槽位放 1 个；左键把鼠标上的物品尽量平均分配到滑过的槽位。 */
    private void distributeDrag(Minecraft mc, int button) {
        ItemStack carried = mc.player.inventoryMenu.getCarried();
        if (carried.isEmpty()) return;
        List<Integer> valid = new ArrayList<>();
        for (int idx : dragSlots) {
            ItemStack st = mc.player.getInventory().getItem(idx);
            if (st.isEmpty() || (ItemStack.isSameItemSameComponents(st, carried) && st.getCount() < st.getMaxStackSize())) {
                valid.add(idx);
            }
        }
        if (valid.isEmpty()) return;
        if (button == 1) {
            for (int idx : valid) service.cursorClick(mc, idx, 1);
            return;
        }
        int total = carried.getCount();
        int n = valid.size();
        int base = total / n;
        int rem = total % n;
        for (int i = 0; i < n; i++) {
            int k = base + (i < rem ? 1 : 0);
            if (k <= 0) continue;
            int idx = valid.get(i);
            int now = mc.player.inventoryMenu.getCarried().getCount();
            if (k >= now) {
                service.cursorClick(mc, idx, 0);
            } else {
                for (int j = 0; j < k; j++) service.cursorClick(mc, idx, 1);
            }
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (minecraft == null || minecraft.player == null) return;
        if (service.mode() == StorageService.Mode.IDLE && !pendingActions.isEmpty()) {
            pendingActions.poll().run();
        }
    }

    private void depositSlot(int invIdx) {
        if (minecraft == null || minecraft.player == null) return;
        ItemStack st = minecraft.player.getInventory().getItem(invIdx);
        if (!st.isEmpty()) service.requestDeposit(minecraft, invIdx, st, st.getCount(), false);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mouseX >= left && mouseX < left + panelW && mouseY >= top && mouseY < top + panelH) {
            String q = query();
            boolean gview = globalView || service.activeZone() == null;
            boolean showCraft = craftTab && cfg.showCraftingTab && !gview;
            boolean showContainers = containerTab && !showCraft;
            int total;
            if (showContainers) {
                total = service.selectedContainer() == null
                        ? service.zoneContainers(minecraft).size()
                        : service.containerContents(service.selectedContainer()).size();
            } else if (showCraft) {
                total = service.filteredRecipeGroups(q).size();
            } else if (gview) {
                total = service.globalItems(minecraft, q).size();
            } else {
                List<StorageService.ItemEntry> list = service.filteredItems(q);
                if (list.isEmpty() && !q.trim().isEmpty()) {
                    total = service.otherZoneItems(minecraft, q).size();
                } else {
                    total = list.size();
                }
            }
            int maxScroll = Math.max(0, (total + cols - 1) / cols - rows);
            // 滚轮一格至少滚动 1 行，长列表更快
            int step = (int) Math.signum(scrollY);
            scroll = Math.max(0, Math.min(maxScroll, scroll - step));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void mouseMoved(double x, double y) {
        lastMouseX = x;
        lastMouseY = y;
        super.mouseMoved(x, y);
    }

    private int historyIndex = -1;

    private void pushSearchHistory(String q) {
        if (q == null || q.trim().isEmpty()) return;
        java.util.List<String> hist = OmniConfig.get().searchHistory;
        hist.remove(q);
        hist.add(0, q);
        while (hist.size() > 8) hist.remove(hist.size() - 1);
        OmniConfig.save();
        historyIndex = -1;
    }

    private void cycleSearchHistory(int dir) {
        java.util.List<String> hist = OmniConfig.get().searchHistory;
        if (hist.isEmpty()) return;
        historyIndex = Math.max(-1, Math.min(hist.size() - 1, historyIndex + dir));
        if (historyIndex < 0) {
            if (searchBox != null) searchBox.setValue("");
        } else if (searchBox != null) {
            searchBox.setValue(hist.get(historyIndex));
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (noteBox != null && noteBox.isFocused()) {
            if (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER) {
                StorageService.setContainerNote(minecraft, service.selectedContainer(), noteBox.getValue());
                setFocused(null);
                return true;
            }
            if (event.key() == GLFW.GLFW_KEY_ESCAPE) {
                setFocused(null);
                return true;
            }
        }
        if (searchBox != null && searchBox.isFocused()) {
            if (event.key() == GLFW.GLFW_KEY_UP) {
                cycleSearchHistory(1);
                return true;
            }
            if (event.key() == GLFW.GLFW_KEY_DOWN) {
                cycleSearchHistory(-1);
                return true;
            }
        }
        if (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER) {
            if (searchBox != null && searchBox.isFocused()) {
                pushSearchHistory(searchBox.getValue());
                setFocused(null);
                return true;
            }
        }
        if (searchBox != null && !searchBox.isFocused() && event.key() == GLFW.GLFW_KEY_SLASH) {
            setFocused(searchBox);
            return true;
        }
        if (searchBox != null && searchBox.isFocused() && event.key() == GLFW.GLFW_KEY_ESCAPE
                && !searchBox.getValue().isEmpty()) {
            searchBox.setValue("");
            return true;
        }
        if (OmniTerminal.jeiLoaded && (searchBox == null || !searchBox.isFocused())) {
            if (JeiBridge.handleKey(minecraft, event, lastMouseX, lastMouseY)) return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        pendingActions.clear();
        dragging = false;
        if (openingChild) {
            openingChild = false;
            super.removed();
            return;
        }
        service.cancel(minecraft);
        service.selectContainer(null);
        if (minecraft != null && minecraft.player != null) service.returnCarriedToInventory(minecraft);
        super.removed();
    }

    private void openIngredientEditor(List<Holder<Item>> opts) {
        openingChild = true;
        minecraft.setScreen(new IngredientScreen(this, opts));
    }
    // ------------------------------------------------------------------ JEI 集成用的公开访问器

    public int panelLeft() { return left; }
    public int panelTop() { return top; }
    public int panelWidth() { return panelW; }
    public int panelHeight() { return panelH; }

    /** 鼠标下的物品（终端网格 / 合成结果 / 背包槽位），供 JEI 显示配方与用途。 */
    public ItemStack jeiIngredientAt(double mx, double my) {
        if (mx >= gridX && mx < gridX + gridW && my >= gridY && my < gridY + gridH) {
            int col = (int) Math.floor((mx - gridX) / CELL);
            int row = (int) Math.floor((my - gridY) / CELL);
            int idx = scroll * cols + row * cols + col;
            boolean gview = globalView || service.activeZone() == null;
            if (containerTab && !(craftTab && cfg.showCraftingTab)) {
                if (service.selectedContainer() == null) {
                    List<StorageService.ContainerEntry> clist = service.zoneContainers(minecraft);
                    if (idx < clist.size()) return clist.get(idx).icon();
                } else {
                    List<ItemStack> citems = service.containerContents(service.selectedContainer());
                    if (idx < citems.size()) return citems.get(idx);
                }
                return ItemStack.EMPTY;
            }
            if (craftTab && cfg.showCraftingTab && !gview) {
                List<StorageService.RecipeGroup> list = service.filteredRecipeGroups(query());
                if (idx < list.size()) return list.get(idx).result();
            } else if (gview) {
                List<StorageService.GlobalItem> list = service.globalItems(minecraft, query());
                if (idx < list.size()) return list.get(idx).icon();
            } else {
                List<StorageService.ItemEntry> list = service.filteredItems(query());
                if (idx < list.size()) return list.get(idx).icon();
            }
        }
        int invIdx = inventoryIndexAt(mx, my);
        if (invIdx >= 0 && minecraft != null && minecraft.player != null) {
            ItemStack st = minecraft.player.getInventory().getItem(invIdx);
            if (!st.isEmpty()) return st;
        }
        return ItemStack.EMPTY;
    }

    public int[] jeiAreaAt(double mx, double my) {
        if (mx >= gridX && mx < gridX + gridW && my >= gridY && my < gridY + gridH) {
            int col = (int) Math.floor((mx - gridX) / CELL);
            int row = (int) Math.floor((my - gridY) / CELL);
            return new int[]{gridX + col * CELL, gridY + row * CELL, CELL, CELL};
        }
        int invIdx = inventoryIndexAt(mx, my);
        if (invIdx >= 0) {
            if (invIdx < 9) return new int[]{invX + invIdx * CELL, hotY, CELL, CELL};
            int rel = invIdx - 9;
            return new int[]{invX + (rel % 9) * CELL, invY + (rel / 9) * CELL, CELL, CELL};
        }
        return new int[]{0, 0, 0, 0};
    }
}
