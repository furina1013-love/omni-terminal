package com.omniterm;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** 游戏内配置界面（通过 Mod Menu 打开）。每个设置项直接修改并保存到 config/omni-terminal.json。 */
public final class ConfigScreen extends Screen {
    private static final int ROW_H = 18;
    private static final int PANEL_W = 320;

    private final Screen parent;
    private final List<Row> rows = new ArrayList<>();
    private int left;
    private int top;
    private int panelH;

    private static final class Row {
        final String label;
        final Supplier<String> value;
        final boolean toggle;
        final Consumer<Integer> adjust;

        Row(String label, Supplier<String> value, boolean toggle, Consumer<Integer> adjust) {
            this.label = label;
            this.value = value;
            this.toggle = toggle;
            this.adjust = adjust;
        }
    }

    public ConfigScreen(Screen parent) {
        super(Component.literal("Omni Terminal Config"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        rows.clear();
        rows.add(new Row("界面偏移 X", () -> String.valueOf(OmniConfig.get().guiOffsetX), false,
                d -> { OmniConfig c = OmniConfig.get(); c.guiOffsetX = clamp(c.guiOffsetX + d * 10, -400, 400); OmniConfig.save(); }));
        rows.add(new Row("界面偏移 Y", () -> String.valueOf(OmniConfig.get().guiOffsetY), false,
                d -> { OmniConfig c = OmniConfig.get(); c.guiOffsetY = clamp(c.guiOffsetY + d * 10, -400, 400); OmniConfig.save(); }));
        rows.add(new Row("网格列数", () -> String.valueOf(OmniConfig.get().gridColumns), false,
                d -> { OmniConfig c = OmniConfig.get(); c.gridColumns = clamp(c.gridColumns + d, 5, 12); OmniConfig.save(); }));
        rows.add(new Row("网格行数", () -> String.valueOf(OmniConfig.get().gridRows), false,
                d -> { OmniConfig c = OmniConfig.get(); c.gridRows = clamp(c.gridRows + d, 3, 8); OmniConfig.save(); }));
        rows.add(new Row("扫描半径(0=跟随)", () -> String.valueOf((int) OmniConfig.get().scanRadius), false,
                d -> { OmniConfig c = OmniConfig.get(); c.scanRadius = clamp((int) c.scanRadius + d, 0, 64); OmniConfig.save(); }));
        rows.add(new Row("打开超时(ms)", () -> String.valueOf(OmniConfig.get().openTimeoutMs), false,
                d -> { OmniConfig c = OmniConfig.get(); c.openTimeoutMs = clamp(c.openTimeoutMs + d * 100, 800, 5000); OmniConfig.save(); }));
        rows.add(new Row("点击结算(tick)", () -> String.valueOf(OmniConfig.get().settleTicks), false,
                d -> { OmniConfig c = OmniConfig.get(); c.settleTicks = clamp(c.settleTicks + d, 0, 10); OmniConfig.save(); }));
        rows.add(new Row("只扫可交互的容器", () -> OmniConfig.get().respectInteractionRange ? "开" : "关", true,
                d -> { OmniConfig c = OmniConfig.get(); c.respectInteractionRange = !c.respectInteractionRange; OmniConfig.save(); }));
        rows.add(new Row("打开终端时重新扫描", () -> OmniConfig.get().rescanOnOpen ? "开" : "关", true,
                d -> { OmniConfig c = OmniConfig.get(); c.rescanOnOpen = !c.rescanOnOpen; OmniConfig.save(); }));
        rows.add(new Row("显示背包面板", () -> OmniConfig.get().showInventory ? "开" : "关", true,
                d -> { OmniConfig c = OmniConfig.get(); c.showInventory = !c.showInventory; OmniConfig.save(); }));
        rows.add(new Row("显示合成页签", () -> OmniConfig.get().showCraftingTab ? "开" : "关", true,
                d -> { OmniConfig c = OmniConfig.get(); c.showCraftingTab = !c.showCraftingTab; OmniConfig.save(); }));
        rows.add(new Row("合成成品进容器", () -> OmniConfig.get().craftOutputToContainer ? "开" : "关", true,
                d -> { OmniConfig c = OmniConfig.get(); c.craftOutputToContainer = !c.craftOutputToContainer; OmniConfig.save(); }));
        rows.add(new Row("与箱子追踪共享缓存", () -> OmniConfig.get().shareChestTrackerCache ? "开" : "关", true,
                d -> { OmniConfig c = OmniConfig.get(); c.shareChestTrackerCache = !c.shareChestTrackerCache; OmniConfig.save(); }));
        rows.add(new Row("显示分区范围", () -> OmniConfig.get().showZoneRange ? "开" : "关", true,
                d -> { OmniConfig c = OmniConfig.get(); c.showZoneRange = !c.showZoneRange; OmniConfig.save(); }));
        rows.add(new Row("显示分区名标签", () -> OmniConfig.get().showZoneLabels ? "开" : "关", true,
                d -> { OmniConfig c = OmniConfig.get(); c.showZoneLabels = !c.showZoneLabels; OmniConfig.save(); }));
        rows.add(new Row("自动重扫(秒,0=关)", () -> String.valueOf(OmniConfig.get().autoRescanSeconds), false,
                d -> { OmniConfig c = OmniConfig.get(); c.autoRescanSeconds = clamp(c.autoRescanSeconds + d * 10, 0, 600); OmniConfig.save(); }));
        rows.add(new Row("分区安全边距(格)", () -> String.format("%.1f", OmniConfig.get().zoneSafeMargin), false,
                d -> { OmniConfig c = OmniConfig.get(); c.zoneSafeMargin = clamp((int) Math.round(c.zoneSafeMargin * 10) + d * 2, 0, 30) / 10.0; OmniConfig.save(); }));
        rows.add(new Row("分区自定范围(0=自动)", () -> OmniConfig.get().zoneCustomReach <= 0 ? "自动" : String.format("%.1f", OmniConfig.get().zoneCustomReach), false,
                d -> { OmniConfig c = OmniConfig.get(); double v = c.zoneCustomReach + d * 0.5; c.zoneCustomReach = v < 0.5 ? 0 : Math.min(10.0, v); OmniConfig.save(); }));
        rows.add(new Row("只显示可做配方", () -> OmniConfig.get().craftableOnly ? "开" : "关", true,
                d -> { OmniConfig c = OmniConfig.get(); c.craftableOnly = !c.craftableOnly; OmniConfig.save(); }));
        rows.add(new Row("显示可合成数量", () -> OmniConfig.get().showCraftableCount ? "开" : "关", true,
                d -> { OmniConfig c = OmniConfig.get(); c.showCraftableCount = !c.showCraftableCount; OmniConfig.save(); }));

        panelH = 34 + rows.size() * ROW_H + 30;
        left = (width - PANEL_W) / 2;
        top = (height - panelH) / 2;
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static boolean inRect(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor gg, int mouseX, int mouseY, float delta) {
        gg.fill(left, top, left + PANEL_W, top + panelH, 0xF012161C);
        gg.outline(left, top, PANEL_W, panelH, 0xFF3E7CB8);
        gg.text(font, Component.literal("OMNI TERMINAL · 配置"), left + 12, top + 10, 0xFF8FD3FF);
        int y0 = top + 30;
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            int y = y0 + i * ROW_H;
            gg.text(font, Component.literal(r.label), left + 12, y + 3, 0xFFB0B8C4);
            if (r.toggle) {
                drawButton(gg, left + 212, y, 80, 14, r.value.get(), inRect(mouseX, mouseY, left + 212, y, 80, 14));
            } else {
                drawButton(gg, left + 196, y, 14, 14, "-", inRect(mouseX, mouseY, left + 196, y, 14, 14));
                gg.centeredText(font, Component.literal(r.value.get()), left + 243, y + 3, 0xFFFFFFFF);
                drawButton(gg, left + 276, y, 14, 14, "+", inRect(mouseX, mouseY, left + 276, y, 14, 14));
            }
        }
        int by = top + panelH - 22;
        drawButton(gg, left + PANEL_W - 84, by, 72, 14, "完成", inRect(mouseX, mouseY, left + PANEL_W - 84, by, 72, 14));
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
        if (inRect(mx, my, left + PANEL_W - 84, by, 72, 14)) {
            onClose();
            return true;
        }
        int y0 = top + 30;
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            int y = y0 + i * ROW_H;
            if (my < y || my >= y + 14) continue;
            if (r.toggle) {
                if (mx >= left + 212 && mx < left + 292) {
                    r.adjust.accept(0);
                    return true;
                }
            } else {
                if (mx >= left + 196 && mx < left + 210) {
                    r.adjust.accept(-1);
                    return true;
                }
                if (mx >= left + 276 && mx < left + 290) {
                    r.adjust.accept(1);
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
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
