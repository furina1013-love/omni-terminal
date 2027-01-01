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
import net.minecraft.core.BlockPos;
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
            // 容器视图选中 / 悬停的容器高亮（白色）
            BlockPos hl = StorageService.get().selectedContainer();
            if (hl == null) hl = StorageService.get().hoveredContainer();
            if (hl != null && mc.level != null) {
                drawBox(vc, pose, hl, cam, 255, 255, 255, 4.0f);
            }
            // 终端里搜索时，在世界内高亮包含匹配物品的容器
            if (mc.screen instanceof TerminalScreen) {
                String q = TerminalScreen.currentQuery();
                if (q != null && !q.trim().isEmpty()) {
                    for (BlockPos pos : StorageService.get().matchingContainers(q)) {
                        drawBox(vc, pose, pos, cam, 255, 214, 90, 3.0f);
                    }
                }
            }
            bs.endBatch();
        });
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(OmniTerminal.MOD_ID, "zone_hud"), ZoneOverlay::renderHud);
    }

    private static void drawBox(VertexConsumer vc, PoseStack.Pose pose, BlockPos pos, Vec3 cam,
                                int r, int g, int b, float width) {
        double e = 0.006;
        double x1 = pos.getX() - e - cam.x, y1 = pos.getY() - e - cam.y, z1 = pos.getZ() - e - cam.z;
        double x2 = pos.getX() + 1 + e - cam.x, y2 = pos.getY() + 1 + e - cam.y, z2 = pos.getZ() + 1 + e - cam.z;
        line(vc, pose, x1, y1, z1, x2, y1, z1, r, g, b, width);
        line(vc, pose, x2, y1, z1, x2, y1, z2, r, g, b, width);
        line(vc, pose, x2, y1, z2, x1, y1, z2, r, g, b, width);
        line(vc, pose, x1, y1, z2, x1, y1, z1, r, g, b, width);
        line(vc, pose, x1, y2, z1, x2, y2, z1, r, g, b, width);
        line(vc, pose, x2, y2, z1, x2, y2, z2, r, g, b, width);
        line(vc, pose, x2, y2, z2, x1, y2, z2, r, g, b, width);
        line(vc, pose, x1, y2, z2, x1, y2, z1, r, g, b, width);
        line(vc, pose, x1, y1, z1, x1, y2, z1, r, g, b, width);
        line(vc, pose, x2, y1, z1, x2, y2, z1, r, g, b, width);
        line(vc, pose, x2, y1, z2, x2, y2, z2, r, g, b, width);
        line(vc, pose, x1, y1, z2, x1, y2, z2, r, g, b, width);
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
        List<ZoneStore.Zone> zones = ZoneStore.zonesFor(mc);
        // 分区名标签：始终显示（锚点在视野内 → 画在锚点上方；不在视野内但很近 → 顶部居中列出）
        int offScreen = 0;
        Vec3 pp = mc.player.position();
        for (ZoneStore.Zone z : zones) {
            Vec3 anchorTop = new Vec3(z.x + 0.5, z.y + 2.4, z.z + 0.5);
            double dist = pp.distanceTo(anchorTop);
            double[] sp = project(mc, anchorTop, gg.guiWidth(), gg.guiHeight());
            boolean onScreen = sp != null && sp[2] <= 96 && sp[0] >= 16 && sp[0] <= gg.guiWidth() - 16
                    && sp[1] >= 12 && sp[1] <= gg.guiHeight() - 30;
            if (onScreen) {
                int w = mc.font.width(z.name);
                int tx = (int) Math.round(sp[0] - w / 2.0);
                int ty = (int) Math.round(sp[1]);
                int zc = 0xFF000000 | z.color;
                gg.fill(tx - 3, ty - 2, tx + w + 3, ty + 10, 0xA0000000);
                gg.outline(tx - 4, ty - 3, w + 8, 14, zc);
                gg.text(mc.font, z.name, tx, ty, 0xFFFFFFFF, true);
            } else if (dist <= 32 && offScreen < 3) {
                // 很近但不在视野里：顶部居中显示「箭头 名字 N格」
                double dx = z.x + 0.5 - pp.x;
                double dz = z.z + 0.5 - pp.z;
                String label = z.name + " " + (int) Math.ceil(dist) + "格";
                int w = mc.font.width(label);
                int tx = gg.guiWidth() / 2 - w / 2;
                int ty = 16 + offScreen * 12;
                int zc = 0xFF000000 | z.color;
                gg.fill(tx - 14, ty - 2, tx + w + 4, ty + 10, 0xA0000000);
                gg.outline(tx - 15, ty - 3, w + 20, 14, zc);
                org.joml.Vector3f dir = new org.joml.Vector3f((float) dx, 0f, (float) dz);
                new org.joml.Quaternionf(mc.gameRenderer.getMainCamera().rotation()).conjugate().transform(dir);
                drawArrow(gg, tx - 8, ty + 4, Math.atan2(dir.z, dir.x), 0xFFFFFFFF);
                gg.text(mc.font, label, tx, ty, 0xFFFFFFFF, true);
                offScreen++;
            }
        }
        ZoneStore.Zone az = StorageService.get().activeZone();
        int x = 4;
        int y = 4;
        String line;
        if (az != null) {
            line = "分区: " + az.name;
        } else {
            ZoneStore.Zone nearest = null;
            double nd = Double.MAX_VALUE;
            for (ZoneStore.Zone z : zones) {
                double d = pp.distanceTo(new Vec3(z.x + 0.5, z.y + 1.6, z.z + 0.5));
                if (d < nd) { nd = d; nearest = z; }
            }
            line = nearest == null ? "未在分区内（终端为全局视图）"
                    : "未在分区内 · 最近分区: " + nearest.name + " " + (int) Math.ceil(nd) + "格";
        }
        if (az != null && !az.queue.isEmpty()) line += " · 队列 " + az.queue.size();
        gg.text(mc.font, line, x, y, 0xFFFFFFFF, true);
        // "前往分区"指引：经验条上方居中，箭头按镜头朝向实时旋转
        boolean guidanceShown = false;
        for (ZoneStore.Zone z : zones) {
            if (z.queue.isEmpty()) continue;
            Vec3 p = mc.player.position();
            double dx = z.x + 0.5 - p.x;
            double dz = z.z + 0.5 - p.z;
            double dist = Math.sqrt(dx * dx + dz * dz + (z.y - p.y) * (z.y - p.y));
            String label = "前往「" + z.name + "」" + (int) Math.ceil(dist) + "格 · 队列 " + z.queue.size();
            int tw = mc.font.width(label);
            int cx = gg.guiWidth() / 2;
            int ty = gg.guiHeight() - 64;
            int tx = cx - tw / 2;
            org.joml.Vector3f dir = new org.joml.Vector3f((float) dx, 0f, (float) dz);
            new org.joml.Quaternionf(mc.gameRenderer.getMainCamera().rotation()).conjugate().transform(dir);
            double angle = Math.atan2(dir.z, dir.x);
            drawArrow(gg, tx - 14, ty + 4, angle, 0xFFFFD36E);
            gg.text(mc.font, label, tx, ty, 0xFFFFD36E, true);
            guidanceShown = true;
            break;
        }
        // 没有队列时，显示"定位"指引（全局视图 Ctrl+点击其它分区的物品）
        String locateId = StorageService.get().locateZoneId();
        if (!guidanceShown && locateId != null) {
            ZoneStore.Zone lz = ZoneStore.findById(locateId);
            if (lz != null && mc.player != null) {
                Vec3 p = mc.player.position();
                double dx = lz.x + 0.5 - p.x;
                double dz = lz.z + 0.5 - p.z;
                double dist = Math.sqrt(dx * dx + dz * dz + (lz.y - p.y) * (lz.y - p.y));
                String label = "定位「" + lz.name + "」" + (int) Math.ceil(dist) + "格 · "
                        + StorageService.get().locateItem().getHoverName().getString();
                int tw = mc.font.width(label);
                int cx = gg.guiWidth() / 2;
                int ty = gg.guiHeight() - 64;
                int tx = cx - tw / 2;
                org.joml.Vector3f dir = new org.joml.Vector3f((float) dx, 0f, (float) dz);
                new org.joml.Quaternionf(mc.gameRenderer.getMainCamera().rotation()).conjugate().transform(dir);
                double angle = Math.atan2(dir.z, dir.x);
                drawArrow(gg, tx - 14, ty + 4, angle, 0xFF9CDCFE);
                gg.text(mc.font, label, tx, ty, 0xFF9CDCFE, true);
            }
        }
    }

    /** 可旋转的 2D 箭头（指向 +x 时 angle=0，angle 为屏幕坐标系弧度）。 */
    private static void drawArrow(GuiGraphicsExtractor gg, int cx, int cy, double angle, int color) {
        org.joml.Matrix3x2fStack pose = gg.pose();
        pose.pushMatrix();
        pose.translate((float) cx, (float) cy);
        pose.rotate((float) angle);
        gg.fill(-10, -1, 3, 1, color);
        for (int i = 0; i < 4; i++) {
            int half = 4 - i;
            gg.fill(2 + i, -half, 3 + i, half, color);
        }
        pose.popMatrix();
    }

    /** 把世界坐标投影到屏幕坐标：返回 {sx, sy, 距离}，在镜头背后时返回 null。 */
    private static double[] project(Minecraft mc, Vec3 world, int guiW, int guiH) {
        try {
            Vec3 camPos = mc.gameRenderer.getMainCamera().position();
            Vec3 rel = world.subtract(camPos);
            org.joml.Vector3f v = new org.joml.Vector3f((float) rel.x, (float) rel.y, (float) rel.z);
            new org.joml.Quaternionf(mc.gameRenderer.getMainCamera().rotation()).conjugate().transform(v);
            if (v.z >= -0.1f) return null;
            double depth = -v.z;
            double f = (guiH / 2.0) / Math.tan(Math.toRadians(mc.gameRenderer.getMainCamera().getFov()) / 2.0);
            double sx = guiW / 2.0 + (v.x / depth) * f;
            double sy = guiH / 2.0 - (v.y / depth) * f;
            return new double[]{sx, sy, Math.sqrt(rel.x * rel.x + rel.y * rel.y + rel.z * rel.z)};
        } catch (Exception e) {
            return null;
        }
    }

    private static String arrowFor(double dx, double dz) {
        String[] arrows = {"→", "↘", "↓", "↙", "←", "↖", "↑", "↗"};
        double deg = Math.toDegrees(Math.atan2(dz, dx));
        int idx = (int) Math.round(deg / 45.0) & 7;
        return arrows[idx];
    }
}
