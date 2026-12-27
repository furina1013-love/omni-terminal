package com.omniterm;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * 分区管理界面：列出当前世界的分区（名称、颜色、距离、缓存容器/物品种类/上次扫描），
 * 可在此创建分区（以当前站立点为入口锚点）、删除分区、切换范围显示。
 */
public final class ZoneScreen extends Screen {
    private static final int ROW_H = 20;
    private static final int MAX_ROWS = 8;
    private static final int PANEL_W = 320;

    private final Screen parent;
    private int left;
    private int top;
    private int panelH;
    private int scroll;

    public ZoneScreen(Screen parent) {
        super(Component.literal("Zones"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        panelH = 34 + MAX_ROWS * ROW_H + 34;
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

    private void drawButton(GuiGraphicsExtractor gg, int x, int y, int w, int h, String label, boolean hover) {
        gg.fill(x, y, x + w, y + h, hover ? 0xFF2A5A8C : 0xFF1B3550);
        gg.outline(x, y, w, h, 0xFF4A90D9);
        gg.centeredText(font, Component.literal(label), x + w / 2, y + (h - 8) / 2, 0xFFFFFFFF);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor gg, int mouseX, int mouseY, float delta) {
        gg.fill(left, top, left + PANEL_W, top + panelH, 0xF012161C);
        gg.outline(left, top, PANEL_W, panelH, 0xFF3E7CB8);
        gg.text(font, Component.literal("分区管理（入口锚点 2.5 格内即激活该分区）"), left + 12, top + 10, 0xFF8FD3FF);
        List<ZoneStore.Zone> zones = ZoneStore.zonesFor(minecraft);
        int maxScroll = Math.max(0, zones.size() - MAX_ROWS);
        if (scroll > maxScroll) scroll = maxScroll;
        if (zones.isEmpty()) {
            gg.text(font, Component.literal("当前世界还没有分区"), left + 12, top + 40, 0xFFB0B8C4);
            gg.text(font, Component.literal("站在想作为入口的位置（例如房间中心）"), left + 12, top + 54, 0xFFB0B8C4);
            gg.text(font, Component.literal("再点下方「在此创建分区」"), left + 12, top + 68, 0xFFB0B8C4);
        }
        for (int i = 0; i < Math.min(MAX_ROWS, zones.size()); i++) {
            ZoneStore.Zone z = zones.get(scroll + i);
            int y = top + 30 + i * ROW_H;
            gg.fill(left + 10, y + 2, left + 22, y + 14, 0xFF000000 | z.color);
            gg.outline(left + 10, y + 2, 12, 12, 0xFFE0E0E0);
            gg.text(font, Component.literal(trim(z.name, 90)), left + 28, y + 4, 0xFFFFFFFF);
            int containers = z.snapshots.size();
            int kinds = 0;
            long stacks = 0;
            for (StorageService.Snapshot s : z.snapshots.values()) {
                for (var st : s.slots()) {
                    if (!st.isEmpty()) {
                        kinds++;
                        stacks++;
                    }
                }
            }
            String info = "(" + z.x + "," + z.y + "," + z.z + ") 容器 " + containers + " · 物品 " + kinds + " 组";
            gg.text(font, Component.literal(trim(info, 150)), left + 28, y + 12, 0xFF9CB0C4);
            double dist = minecraft.player == null ? 0 : minecraft.player.position().distanceTo(new net.minecraft.world.phys.Vec3(z.x + 0.5, z.y, z.z + 0.5));
            String dstr = (int) dist + "格";
            gg.text(font, Component.literal(dstr), left + 242, y + 4, 0xFFE6C07B);
            boolean hoverDel = inRect(mouseX, mouseY, left + 270, y + 2, 40, 14);
            gg.fill(left + 270, y + 2, left + 310, y + 16, hoverDel ? 0xFF7A2A2A : 0xFF3A1F1F);
            gg.outline(left + 270, y + 2, 40, 14, 0xFF8A4A4A);
            gg.centeredText(font, Component.literal("删除"), left + 290, y + 5, 0xFFFFFFFF);
        }
        int by = top + panelH - 24;
        drawButton(gg, left + 12, by, 96, 14, "在此创建分区", inRect(mouseX, mouseY, left + 12, by, 96, 14));
        drawButton(gg, left + 114, by, 92, 14, OmniConfig.get().showZoneRange ? "范围显示:开" : "范围显示:关",
                inRect(mouseX, mouseY, left + 114, by, 92, 14));
        drawButton(gg, left + PANEL_W - 68, by, 56, 14, "完成", inRect(mouseX, mouseY, left + PANEL_W - 68, by, 56, 14));
        super.extractRenderState(gg, mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();
        int by = top + panelH - 24;
        if (inRect(mx, my, left + 12, by, 96, 14)) {
            ZoneStore.Zone z = ZoneStore.create(minecraft, "分区 " + (ZoneStore.zonesFor(minecraft).size() + 1));
            if (z != null) {
                StorageService.get().updateActiveZone(minecraft);
            }
            return true;
        }
        if (inRect(mx, my, left + 114, by, 92, 14)) {
            OmniConfig c = OmniConfig.get();
            c.showZoneRange = !c.showZoneRange;
            OmniConfig.save();
            return true;
        }
        if (inRect(mx, my, left + PANEL_W - 68, by, 56, 14)) {
            onClose();
            return true;
        }
        List<ZoneStore.Zone> zones = ZoneStore.zonesFor(minecraft);
        for (int i = 0; i < Math.min(MAX_ROWS, zones.size()); i++) {
            ZoneStore.Zone z = zones.get(scroll + i);
            int y = top + 30 + i * ROW_H;
            if (my >= y + 2 && my < y + 16 && mx >= left + 270 && mx < left + 310) {
                ZoneStore.delete(minecraft, z);
                StorageService.get().updateActiveZone(minecraft);
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int n = ZoneStore.zonesFor(minecraft).size();
        int maxScroll = Math.max(0, n - MAX_ROWS);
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
