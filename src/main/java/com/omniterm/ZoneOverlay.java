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
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

/**
 * 分区范围渲染（世界内线框，锚点固定不随玩家移动）与 HUD（当前分区 + 取物队列指引）。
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
                // 实际可交互的容器：方块 AABB 到眼睛 < reach；方块中心最远可到 reach + sqrt(3)/2
                double r = z.reach + 0.87;
                int cr = (z.color >> 16) & 0xFF;
                int cg = (z.color >> 8) & 0xFF;
                int cb = z.color & 0xFF;
                // 提亮颜色，更显眼
                cr = cr + (int) ((255 - cr) * 0.35);
                cg = cg + (int) ((255 - cg) * 0.35);
                cb = cb + (int) ((255 - cb) * 0.35);
                int colR = cr, colG = cg, colB = cb;
                // 水平纬线（多个高度）
                int[] lats = {-60, -45, -30, -15, 0, 15, 30, 45, 60};
                int ringSeg = 30;
                for (int lat : lats) {
                    double latRad = Math.toRadians(lat);
                    double rr = r * Math.cos(latRad);
                    double yy = cy + r * Math.sin(latRad);
                    double px = cx + rr, pz = cz;
                    for (int i = 1; i <= ringSeg; i++) {
                        double a = 2 * Math.PI * i / ringSeg;
                        double nx = cx + rr * Math.cos(a);
                        double nz = cz + rr * Math.sin(a);
                        line(vc, pose, px, yy, pz, nx, yy, nz, colR, colG, colB);
                        px = nx;
                        pz = nz;
                    }
                }
                // 竖直经线（4 个方向）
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
                        line(vc, pose, prevX, prevY, prevZ, nx, ny, nz, colR, colG, colB);
                        prevX = nx;
                        prevY = ny;
                        prevZ = nz;
                    }
                }
            }
            bs.endBatch();
        });
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(OmniTerminal.MOD_ID, "zone_hud"), ZoneOverlay::renderHud);
    }

    private static void line(VertexConsumer vc, PoseStack.Pose pose, double x1, double y1, double z1,
                             double x2, double y2, double z2, int r, int g, int b) {
        renderVertex(vc, pose, x1, y1, z1, r, g, b);
        renderVertex(vc, pose, x2, y2, z2, r, g, b);
    }

    private static void renderVertex(VertexConsumer vc, PoseStack.Pose pose, double x, double y, double z, int r, int g, int b) {
        vc.addVertex(pose, (float) x, (float) y, (float) z).setColor(r, g, b, 230).setNormal(pose, 1.0f, 0.0f, 0.0f).setLineWidth(4.0f);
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
        for (ZoneStore.Zone z : ZoneStore.zonesFor(mc)) {
            if (z.queue.isEmpty()) continue;
            Vec3 p = mc.player.position();
            double dx = z.x + 0.5 - p.x;
            double dz = z.z + 0.5 - p.z;
            double dist = Math.sqrt(dx * dx + dz * dz + (z.y - p.y) * (z.y - p.y));
            String arrow = arrowFor(dx, dz);
            gg.text(mc.font, "取物队列 → " + z.name + " " + arrow + " " + (int) Math.ceil(dist) + "格 ("
                    + z.x + "," + z.y + "," + z.z + ")", x, y + 11, 0xFFE6C07B, true);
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
