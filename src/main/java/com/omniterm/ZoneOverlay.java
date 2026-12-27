package com.omniterm;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

/**
 * 分区范围渲染：以锚点眼高为球心、半径 = 该分区有效交互上限（自定范围或创建时上限）的球形范围线框，
 * 固定在世界里不随玩家移动；锚点/球心高亮。HUD：左上显示当前分区，取物队列的"前往分区"指引在经验条上方居中并带箭头。
 */
final class ZoneOverlay {
    private ZoneOverlay() {}

    static void register() {
        LevelRenderEvents.END_MAIN.register(context -> {
            if (!OmniConfig.get().showZoneRange) return;
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || mc.player == null) return;
            List<ZoneStore.Zone> zones = ZoneStore.zonesFor(mc);
            if (zones.isEmpty()) return;
            Vec3 cam = mc.gameRenderer.getMainCamera().position();
            PoseStack ps = context.poseStack();
            PoseStack.Pose pose = ps.last();
            MultiBufferSource.BufferSource bs = context.bufferSource();
            VertexConsumer vc = bs.getBuffer(RenderTypes.lines());
            for (ZoneStore.Zone z : zones) {
                double cx = z.x + 0.5 - cam.x;
                double cy = z.y + 1.62 - cam.y;
                double cz = z.z + 0.5 - cam.z;
                // 真正的可交互范围：方块 AABB 到眼睛距离 < 交互上限，即这个半径的球（不再加 0.87 外扩）
                double r = ZoneStore.effectiveReach(z);
                int cr = (z.color >> 16) & 0xFF;
                int cg = (z.color >> 8) & 0xFF;
                int cb = z.color & 0xFF;
                cr = cr + (int) ((255 - cr) * 0.4);
                cg = cg + (int) ((255 - cg) * 0.4);
                cb = cb + (int) ((255 - cb) * 0.4);
                int[] lats = {-60, -45, -30, -15, 0, 15, 30, 45, 60};
                int ringSeg = 32;
                for (int lat : lats) {
                    double latRad = Math.toRadians(lat);
                    double rr = r * Math.cos(latRad);
                    double yy = cy + r * Math.sin(latRad);
                    double px = cx + rr, pz = cz;
                    for (int i = 1; i <= ringSeg; i++) {
                        double a = 2 * Math.PI * i / ringSeg;
                        double nx = cx + rr * Math.cos(a);
                        double nz = cz + rr * Math.sin(a);
                        line(vc, pose, px, yy, pz, nx, yy, nz, cr, cg, cb, 3.0f);
                        px = nx;
                        pz = nz;
                    }
                }
                int[] azs = {0, 45, 90, 135};
                int merSeg = 24;
                for (int azDeg : azs) {
                    double az = Math.toRadians(azDeg);
                    double ux = Math.cos(az);
                    double uz = Math.sin(az);
                    double prevX = cx, prevY = cy - r, prevZ = cz;
                    for (int i = 1; i <= merSeg; i++) {
                        double t = -Math.PI / 2 + Math.PI * i / merSeg;
                        double nx = cx + r * Math.cos(t) * ux;
                        double ny = cy + r * Math.sin(t);
                        double nz = cz + r * Math.cos(t) * uz;
                        line(vc, pose, prevX, prevY, prevZ, nx, ny, nz, cr, cg, cb, 3.0f);
                        prevX = nx;
                        prevY = ny;
                        prevZ = nz;
                    }
                }
                // 中心高亮：球心（锚点眼高）画亮色十字 + 小圆环，脚下小十字 + 竖线连到球心
                line(vc, pose, cx - 0.4, cy, cz, cx + 0.4, cy, cz, 255, 255, 220, 4.0f);
                line(vc, pose, cx, cy, cz - 0.4, cx, cy, cz + 0.4, 255, 255, 220, 4.0f);
                double smallR = 0.22;
                int smallSeg = 16;
                double spx = cx + smallR, spz = cz;
                for (int i = 1; i <= smallSeg; i++) {
                    double a = 2 * Math.PI * i / smallSeg;
                    double nx = cx + smallR * Math.cos(a);
                    double nz = cz + smallR * Math.sin(a);
                    line(vc, pose, spx, cy, spz, nx, cy, nz, 255, 255, 220, 3.0f);
                    spx = nx;
                    spz = nz;
                }
                double ay = z.y - cam.y;
                line(vc, pose, cx, ay, cz, cx, cy, cz, 255, 255, 220, 3.0f);
                line(vc, pose, cx - 0.3, ay + 0.02, cz, cx + 0.3, ay + 0.02, cz, 255, 255, 220, 3.0f);
                line(vc, pose, cx, ay + 0.02, cz - 0.3, cx, ay + 0.02, cz + 0.3, 255, 255, 220, 3.0f);
            }
            bs.endBatch();
        });
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(OmniTerminal.MOD_ID, "zone_hud"), ZoneOverlay::renderHud);
    }

    private static void line(VertexConsumer vc, PoseStack.Pose pose, double x1, double y1, double z1,
                             double x2, double y2, double z2, int r, int g, int b, float width) {
        vertex(vc, pose, x1, y1, z1, r, g, b, width);
        vertex(vc, pose, x2, y2, z2, r, g, b, width);
    }

    private static void vertex(VertexConsumer vc, PoseStack.Pose pose, double x, double y, double z,
                               int r, int g, int b, float width) {
        vc.addVertex(pose, (float) x, (float) y, (float) z)
                .setColor(r, g, b, 255)
                .setNormal(pose, 1.0f, 0.0f, 0.0f)
                .setLineWidth(width);
    }

    private static void renderHud(GuiGraphicsExtractor gg, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null) return;
        ZoneStore.Zone az = StorageService.get().activeZone();
        int x = 4;
        int y = 4;
        String line = az != null ? "分区: " + az.name : "未在分区内（终端为全局视图）";
        if (az != null && !az.queue.isEmpty()) line += " · 队列 " + az.queue.size();
        gg.text(mc.font, line, x, y, 0xFFFFFFFF, true);
        // "前往分区"指引：经验条上方居中，带方向箭头
        for (ZoneStore.Zone z : ZoneStore.zonesFor(mc)) {
            if (z.queue.isEmpty()) continue;
            Vec3 p = mc.player.position();
            double dx = z.x + 0.5 - p.x;
            double dz = z.z + 0.5 - p.z;
            double dist = Math.sqrt(dx * dx + dz * dz + (z.y - p.y) * (z.y - p.y));
            String arrow = arrowFor(dx, dz);
            Component text = Component.literal(arrow + " 前往「" + z.name + "」" + (int) Math.ceil(dist)
                    + "格 · 队列 " + z.queue.size());
            gg.centeredText(mc.font, text, gg.guiWidth() / 2, gg.guiHeight() - 64, 0xFFFFD36E);
            break;
        }
    }

    private static String arrowFor(double dx, double dz) {
        String[] arrows = {"→", "↘", "↓", "↙", "←", "↖", "↑", "↗"};
        double deg = Math.toDegrees(Math.atan2(dz, dx));
        int idx = (int) Math.round(deg / 45.0) & 7;
        return arrows[idx];
    }
}
