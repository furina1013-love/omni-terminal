package com.omniterm;

import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

/**
 * 分区管理界面：列出当前世界的分区（名称、颜色、坐标、圈选容器数、缓存物品种类、与玩家距离），
 * 可智能创建分区（自动圈选锚点交互距离内留出安全边距的容器）、重圈、删除、切换范围显示与安全边距。
 */
public final class ZoneScreen extends Screen {
    private static final int ROW_H = 20;
    private static final int MAX_ROWS = 8;
    private static final int PANEL_W = 330;
    private static final double[] MARGINS = {0.0, 0.3, 0.5, 0.8, 1.0, 1.5};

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
        gg.text(font, Component.literal("分区管理（锚点 2.5 格内激活 · 智能圈选留边距）"),
                left + 12, top + 10, 0xFF8FD3FF);
        List<ZoneStore.Zone> zones = ZoneStore.zonesFor(minecraft);
        int maxScroll = Math.max(0, zones.size() - MAX_ROWS);
        if (scroll > maxScroll) scroll = maxScroll;
        if (zones.isEmpty()) {
            gg.text(font, Component.literal("当前世界还没有分区"), left + 12, top + 40, 0xFFB0B8C4);
            gg.text(font, Component.literal("站在想作为入口的位置（例如房间中心）"), left + 12, top + 54, 0xFFB0B8C4);
            gg.text(font, Component.literal("再点下方「智能创建分区」自动圈选周围容器"), left + 12, top + 68, 0xFFB0B8C4);
        }
        for (int i = 0; i < Math.min(MAX_ROWS, zones.size()); i++) {
            ZoneStore.Zone z = zones.get(scroll + i);
            int y = top + 30 + i * ROW_H;
            gg.fill(left + 10, y + 2, left + 22, y + 14, 0xFF000000 | z.color);
            gg.outline(left + 10, y + 2, 12, 12, 0xFFE0E0E0);
            gg.text(font, Component.literal(trim(z.name, 86)), left + 28, y + 4, 0xFFFFFFFF);
            int containers = z.containers.size();
            int kinds = 0;
            for (StorageService.Snapshot s : z.snapshots.values()) {
                for (var st : s.slots()) {
                    if (!st.isEmpty()) kinds++;
                }
            }
            String info = "(" + z.x + "," + z.y + "," + z.z + ") 容器 " + containers + " · 物品 " + kinds + " 组";
            gg.text(font, Component.literal(trim(info, 140)), left + 28, y + 12, 0xFF9CB0C4);
            double dist = minecraft.player == null ? 0
                    : minecraft.player.position().distanceTo(new Vec3(z.x + 0.5, z.y, z.z + 0.5));
            gg.text(font, Component.literal((int) dist + "格"), left + 196, y + 4, 0xFFE6C07B);
            boolean hoverReselect = inRect(mouseX, mouseY, left + 232, y + 2, 36, 14);
            gg.fill(left + 232, y + 2, left + 268, y + 16, hoverReselect ? 0xFF2A5A8C : 0xFF1B3550);
            gg.outline(left + 232, y + 2, 36, 14, 0xFF4A90D9);
            gg.centeredText(font, Component.literal("重圈"), left + 250, y + 5, 0xFFFFFFFF);
            boolean hoverDel = inRect(mouseX, mouseY, left + 274, y + 2, 42, 14);
            gg.fill(left + 274, y + 2, left + 316, y + 16, hoverDel ? 0xFF7A2A2A : 0xFF3A1F1F);
            gg.outline(left + 274, y + 2, 42, 14, 0xFF8A4A4A);
            gg.centeredText(font, Component.literal("删除"), left + 295, y + 5, 0xFFFFFFFF);
        }
        int by = top + panelH - 24;
        drawButton(gg, left + 10, by, 104, 14, "智能创建分区", inRect(mouseX, mouseY, left + 10, by, 104, 14));
        drawButton(gg, left + 120, by, 78, 14, OmniConfig.get().showZoneRange ? "范围:开" : "范围:关",
                inRect(mouseX, mouseY, left + 120, by, 78, 14));
        drawButton(gg, left + 204, by, 70, 14, String.format("边距:%.1f", OmniConfig.get().zoneSafeMargin),
                inRect(mouseX, mouseY, left + 204, by, 70, 14));
        drawButton(gg, left + 280, by, 40, 14, "完成", inRect(mouseX, mouseY, left + 280, by, 40, 14));
        super.extractRenderState(gg, mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();
        int by = top + panelH - 24;
        if (inRect(mx, my, left + 10, by, 104, 14)) {
            ZoneStore.Zone z = ZoneStore.create(minecraft, "分区 " + (ZoneStore.zonesFor(minecraft).size() + 1));
            if (z != null) {
                StorageService.get().updateActiveZone(minecraft);
            }
            return true;
        }
        if (inRect(mx, my, left + 120, by, 78, 14)) {
            OmniConfig c = OmniConfig.get();
            c.showZoneRange = !c.showZoneRange;
            OmniConfig.save();
            return true;
        }
        if (inRect(mx, my, left + 204, by, 70, 14)) {
            OmniConfig c = OmniConfig.get();
            double cur = c.zoneSafeMargin;
            double next = MARGINS[0];
            for (int i = 0; i < MARGINS.length; i++) {
                if (MARGINS[i] > cur + 1e-6) {
                    next = MARGINS[i];
                    break;
                }
            }
            c.zoneSafeMargin = next;
            OmniConfig.save();
            return true;
        }
        if (inRect(mx, my, left + 280, by, 40, 14)) {
            onClose();
            return true;
        }
        List<ZoneStore.Zone> zones = ZoneStore.zonesFor(minecraft);
        for (int i = 0; i < Math.min(MAX_ROWS, zones.size()); i++) {
            ZoneStore.Zone z = zones.get(scroll + i);
            int y = top + 30 + i * ROW_H;
            if (my >= y + 2 && my < y + 16 && mx >= left + 232 && mx < left + 268) {
                ZoneStore.reselectContainers(minecraft, z);
                if (StorageService.get().activeZone() == z) {
                    StorageService.get().forceRescan(minecraft);
                }
                return true;
            }
            if (my >= y + 2 && my < y + 16 && mx >= left + 274 && mx < left + 316) {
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
