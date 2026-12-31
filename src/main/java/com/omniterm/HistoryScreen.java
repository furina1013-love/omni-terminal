package com.omniterm;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * 操作记录界面：最近 24 条取物/存入/合成记录，支持"撤销上次存入"。
 */
public final class HistoryScreen extends Screen {
    private static final int ROW_H = 16;
    private static final int MAX_ROWS = 12;
    private static final int PANEL_W = 320;
    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

    private final Screen parent;
    private int left;
    private int top;
    private int panelH;
    private int scroll;
    private String message = "";
    private long messageAt;

    public HistoryScreen(Screen parent) {
        super(Component.literal("Omni Terminal History"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        panelH = 30 + MAX_ROWS * ROW_H + 30;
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
        if (!message.isEmpty() && System.currentTimeMillis() - messageAt < 4000) {
            gg.text(font, Component.literal(trim(message, PANEL_W - 24)), left + 12, top + 10, 0xFFFFD36E);
        } else {
            gg.text(font, Component.literal("操作记录（最近 24 条）"), left + 12, top + 10, 0xFF8FD3FF);
        }
        List<StorageService.LogEntry> log = StorageService.get().log();
        int maxScroll = Math.max(0, log.size() - MAX_ROWS);
        if (scroll > maxScroll) scroll = maxScroll;
        if (log.isEmpty()) {
            gg.text(font, Component.literal("还没有操作记录"), left + 12, top + 34, 0xFFB0B8C4);
        }
        for (int i = 0; i < Math.min(MAX_ROWS, log.size()); i++) {
            StorageService.LogEntry e = log.get(scroll + i);
            int y = top + 28 + i * ROW_H;
            int color = switch (e.kind()) {
                case "存入" -> 0xFF7FD17F;
                case "取出" -> 0xFF9CDCFE;
                case "合成" -> 0xFFE6C07B;
                default -> 0xFFD17F7F;
            };
            String time = TIME_FMT.format(Instant.ofEpochMilli(e.time()));
            String pos = e.pos() == null ? "" : " (" + e.pos().getX() + "," + e.pos().getY() + "," + e.pos().getZ() + ")";
            String line = time + " " + e.kind() + " " + e.ref().getHoverName().getString() + " ×" + e.count() + pos;
            gg.text(font, Component.literal(trim(line, PANEL_W - 24)), left + 12, y, color);
        }
        int by = top + panelH - 22;
        drawButton(gg, left + 12, by, 110, 14, "撤销上次存入", inRect(mouseX, mouseY, left + 12, by, 110, 14));
        drawButton(gg, left + PANEL_W - 64, by, 52, 14, "关闭", inRect(mouseX, mouseY, left + PANEL_W - 64, by, 52, 14));
        super.extractRenderState(gg, mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();
        int by = top + panelH - 22;
        if (inRect(mx, my, left + 12, by, 110, 14)) {
            StorageService.get().undoLastDeposit(minecraft);
            message = StorageService.get().status();
            messageAt = System.currentTimeMillis();
            return true;
        }
        if (inRect(mx, my, left + PANEL_W - 64, by, 52, 14)) {
            onClose();
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int n = StorageService.get().log().size();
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
