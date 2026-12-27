package com.omniterm;

import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

/**
 * 分区管理界面：列出当前世界的分区，可自动分区（识别 16 格内的容器墙并自动挑选站立点成区）、
 * 在当前位置创建分区、重圈、删除、切换范围显示、自定范围与安全边距。
 */
public final class ZoneScreen extends Screen {
    private static final int ROW_H = 20;
    private static final int MAX_ROWS = 8;
    private static final int PANEL_W = 330;
    private static final double[] MARGINS = {0.0, 0.3, 0.5, 0.8, 1.0, 1.5};
    private static final double[] RANGES = {0.0, 2.0, 3.0, 4.0, 4.5, 5.0, 5.5};

    private final Screen parent;
    private int left;
    private int top;
    private int panelH;
    private int scroll;
    private String message = "";
    private long messageAt;
    private ZoneStore.Zone editing;
    private EditBox nameBox;
    private int editingRowY = -1000;

    public ZoneScreen(Screen parent) {
        super(Component.literal("Zones"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        panelH = 34 + MAX_ROWS * ROW_H + 56;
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
        while (out.length() > 24 && font.width(out + "…") > maxWidth) out = out.substring(0, out.length() - 1);
        return out + "…";
    }

    private void drawButton(GuiGraphicsExtractor gg, int x, int y, int w, int h, String label, boolean hover) {
        gg.fill(x, y, x + w, y + h, hover ? 0xFF2A5A8C : 0xFF1B3550);
        gg.outline(x, y, w, h, 0xFF4A90D9);
        gg.centeredText(font, Component.literal(label), x + w / 2, y + (h - 8) / 2, 0xFFFFFFFF);
    }

    private void say(String msg) {
        message = msg;
        messageAt = System.currentTimeMillis();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor gg, int mouseX, int mouseY, float delta) {
        gg.fill(left, top, left + PANEL_W, top + panelH, 0xF012161C);
        gg.outline(left, top, PANEL_W, panelH, 0xFF3E7CB8);
        if (message != null && !message.isEmpty() && System.currentTimeMillis() - messageAt < 4000) {
            gg.text(font, Component.literal(trim(message, PANEL_W - 24)), left + 12, top + 10, 0xFFFFD36E);
        } else {
            gg.text(font, Component.literal("分区管理（点名字重命名 · 自动分区识别 16 格内容器墙）"),
                    left + 12, top + 10, 0xFF8FD3FF);
        }
        List<ZoneStore.Zone> zones = ZoneStore.zonesFor(minecraft);
        int maxScroll = Math.max(0, zones.size() - MAX_ROWS);
        if (scroll > maxScroll) scroll = maxScroll;
        if (zones.isEmpty()) {
            gg.text(font, Component.literal("当前世界还没有分区"), left + 12, top + 36, 0xFFB0B8C4);
            gg.text(font, Component.literal("站在容器墙附近点「自动分区」，会识别容器墙并自动选好站立点"), left + 12, top + 50, 0xFFB0B8C4);
            gg.text(font, Component.literal("或在想使用终端的位置点「在此创建」"), left + 12, top + 64, 0xFFB0B8C4);
        }
        for (int i = 0; i < Math.min(MAX_ROWS, zones.size()); i++) {
            ZoneStore.Zone z = zones.get(scroll + i);
            int y = top + 26 + i * ROW_H;
            gg.fill(left + 10, y + 2, left + 22, y + 14, 0xFF000000 | z.color);
            gg.outline(left + 10, y + 2, 12, 12, 0xFFE0E0E0);
            if (editing != z) {
                gg.text(font, Component.literal(trim(z.name, 84)), left + 28, y + 4, 0xFFFFFFFF);
            }
            int containers = z.containers.size();
            int kinds = 0;
            for (StorageService.Snapshot s : z.snapshots.values()) {
                for (var st : s.slots()) {
                    if (!st.isEmpty()) kinds++;
                }
            }
            String info = "容器 " + containers + " · 物品 " + kinds + " · 范围 "
                    + String.format("%.1f", ZoneStore.effectiveReach(z))
                    + " · (" + z.x + "," + z.y + "," + z.z + ")";
            gg.text(font, Component.literal(trim(info, 138)), left + 28, y + 12, 0xFF9CB0C4);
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
        int by1 = top + panelH - 40;
        int by2 = top + panelH - 22;
        drawButton(gg, left + 10, by1, 86, 14, "自动分区", inRect(mouseX, mouseY, left + 10, by1, 86, 14));
        drawButton(gg, left + 102, by1, 86, 14, "在此创建", inRect(mouseX, mouseY, left + 102, by1, 86, 14));
        drawButton(gg, left + 194, by1, 66, 14, OmniConfig.get().showZoneRange ? "范围:开" : "范围:关",
                inRect(mouseX, mouseY, left + 194, by1, 66, 14));
        drawButton(gg, left + 266, by1, 44, 14, "完成", inRect(mouseX, mouseY, left + 266, by1, 44, 14));
        String rangeLabel = OmniConfig.get().zoneCustomReach <= 0 ? "自定范围:自动"
                : String.format("自定范围:%.1f", OmniConfig.get().zoneCustomReach);
        drawButton(gg, left + 10, by2, 104, 14, rangeLabel, inRect(mouseX, mouseY, left + 10, by2, 104, 14));
        drawButton(gg, left + 120, by2, 84, 14, String.format("边距:%.1f", OmniConfig.get().zoneSafeMargin),
                inRect(mouseX, mouseY, left + 120, by2, 84, 14));
        gg.text(font, Component.literal(trim("0=自动；自定范围小于交互上限时生效", 120)), left + 212, by2 + 3, 0xFF6A7480);
        super.extractRenderState(gg, mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();
        if (editing != null) {
            if (mx >= left + 26 && mx < left + 200 && my >= editingRowY - 3 && my < editingRowY + 15) {
                return super.mouseClicked(event, doubleClick); // 点在输入框内，让 EditBox 处理光标
            }
            commitRename();
        }
        int by1 = top + panelH - 40;
        int by2 = top + panelH - 22;
        if (inRect(mx, my, left + 10, by1, 86, 14)) {
            int created = ZoneStore.autoCreateZones(minecraft);
            StorageService.get().updateActiveZone(minecraft);
            int total = 0;
            for (ZoneStore.Zone z : ZoneStore.zonesFor(minecraft)) total += z.containers.size();
            say(created > 0 ? "自动分区：新建 " + created + " 个分区（共圈选 " + total + " 个容器）"
                    : "16 格内没有发现未分区的容器");
            return true;
        }
        if (inRect(mx, my, left + 102, by1, 86, 14)) {
            ZoneStore.Zone z = ZoneStore.create(minecraft, "分区 " + (ZoneStore.zonesFor(minecraft).size() + 1));
            if (z != null) {
                StorageService.get().updateActiveZone(minecraft);
                say("已在当前位置创建「" + z.name + "」（圈选 " + z.containers.size() + " 个容器）");
            }
            return true;
        }
        if (inRect(mx, my, left + 194, by1, 66, 14)) {
            OmniConfig c = OmniConfig.get();
            c.showZoneRange = !c.showZoneRange;
            OmniConfig.save();
            return true;
        }
        if (inRect(mx, my, left + 266, by1, 44, 14)) {
            onClose();
            return true;
        }
        if (inRect(mx, my, left + 10, by2, 104, 14)) {
            OmniConfig c = OmniConfig.get();
            double cur = c.zoneCustomReach;
            double next = RANGES[0];
            for (int i = 0; i < RANGES.length; i++) {
                if (RANGES[i] > cur + 1e-6) {
                    next = RANGES[i];
                    break;
                }
            }
            c.zoneCustomReach = next;
            OmniConfig.save();
            for (ZoneStore.Zone z : ZoneStore.zonesFor(minecraft)) {
                ZoneStore.reselectContainers(minecraft, z);
            }
            if (StorageService.get().activeZone() != null) {
                StorageService.get().forceRescan(minecraft);
            }
            say(next <= 0 ? "自定范围已设为自动（=交互上限）" : String.format("自定范围已设为 %.1f 格并重新圈选", next));
            return true;
        }
        if (inRect(mx, my, left + 120, by2, 84, 14)) {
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
            say(String.format("安全边距已设为 %.1f 格；可点每行「重圈」或重新创建来应用", next));
            return true;
        }
        List<ZoneStore.Zone> zones = ZoneStore.zonesFor(minecraft);
        for (int i = 0; i < Math.min(MAX_ROWS, zones.size()); i++) {
            ZoneStore.Zone z = zones.get(scroll + i);
            int y = top + 26 + i * ROW_H;
            if (my >= y + 1 && my < y + 16 && mx >= left + 26 && mx < left + 194) {
                startRename(z, y);
                return true;
            }
            if (my >= y + 2 && my < y + 16 && mx >= left + 232 && mx < left + 268) {
                ZoneStore.reselectContainers(minecraft, z);
                if (StorageService.get().activeZone() == z) {
                    StorageService.get().forceRescan(minecraft);
                }
                say("「" + z.name + "」重圈：现在 " + z.containers.size() + " 个容器");
                return true;
            }
            if (my >= y + 2 && my < y + 16 && mx >= left + 274 && mx < left + 316) {
                ZoneStore.delete(minecraft, z);
                StorageService.get().updateActiveZone(minecraft);
                say("已删除「" + z.name + "」");
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    private void startRename(ZoneStore.Zone z, int rowY) {
        cancelRename();
        editing = z;
        editingRowY = rowY;
        nameBox = new EditBox(font, left + 26, rowY - 2, 172, 16, Component.literal("分区名"));
        nameBox.setMaxLength(24);
        nameBox.setValue(z.name);
        addRenderableWidget(nameBox);
        setFocused(nameBox);
        nameBox.setFocused(true);
    }

    private void cancelRename() {
        if (nameBox != null) {
            removeWidget(nameBox);
        }
        nameBox = null;
        editing = null;
        editingRowY = -1000;
    }

    private void commitRename() {
        if (editing != null && nameBox != null) {
            String v = nameBox.getValue().trim();
            if (!v.isEmpty()) {
                editing.name = v.length() > 24 ? v.substring(0, 24) : v;
                if (minecraft != null) ZoneStore.save(minecraft);
                say("已重命名为「" + editing.name + "」");
            }
        }
        cancelRename();
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (editing != null) {
            int k = event.key();
            if (k == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || k == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) {
                commitRename();
                return true;
            }
            if (k == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) {
                cancelRename();
                return true;
            }
            if (nameBox != null && nameBox.keyPressed(event)) return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (editing != null) commitRename();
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
        commitRename();
        if (minecraft != null) minecraft.setScreen(parent);
    }
}
