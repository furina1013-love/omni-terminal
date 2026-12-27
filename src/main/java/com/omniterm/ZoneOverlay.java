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
import net.minecraft.world.Container;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 分区范围渲染（只高亮从锚点眼高出发、与服务端同一判定确实能打开的容器，固定不随玩家移动）
 * 与 HUD（当前分区 + 取物队列/"前往分区"指引）。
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
                Vec3 eye = new Vec3(z.x + 0.5, z.y + 1.62, z.z + 0.5);
                double r2 = z.reach * z.reach;
                int cr = (z.color >> 16) & 0xFF;
                int cg = (z.color >> 8) & 0xFF;
                int cb = z.color & 0xFF;
                cr = cr + (int) ((255 - cr) * 0.35);
                cg = cg + (int) ((255 - cg) * 0.35);
                cb = cb + (int) ((255 - cb) * 0.35);
                // 与服务端一致的判定：方块 AABB 到眼睛距离 < 交互上限；只画能真正打开的容器
                int shown = 0;
                for (BlockPos pos : z.containers) {
                    if (!(mc.level.getBlockEntity(pos) instanceof Container)) continue;
                    if (new AABB(pos).distanceToSqr(eye) >= r2) continue;
                    drawBlockBox(vc, pose, pos, cam, cr, cg, cb, 3.0f);
                    shown++;
                    if (shown >= 512) break;
                }
                // 锚点标记：脚下小十字 + 竖线
                double ax = z.x + 0.5 - cam.x;
                double ay = z.y - cam.y;
                double az = z.z + 0.5 - cam.z;
                line(vc, pose, ax - 0.3, ay + 0.02, az, ax + 0.3, ay + 0.02, az, cr, cg, cb, 3.0f);
                line(vc, pose, ax, ay + 0.02, az - 0.3, ax, ay + 0.02, az + 0.3, cr, cg, cb, 3.0f);
                line(vc, pose, ax, ay, az, ax, ay + 1.62, az, cr, cg, cb, 3.0f);
            }
            bs.endBatch();
        });
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(OmniTerminal.MOD_ID, "zone_hud"), ZoneOverlay::renderHud);
    }

    private static void drawBlockBox(VertexConsumer vc, PoseStack.Pose pose, BlockPos pos, Vec3 cam,
                                     int r, int g, int b, float width) {
        double e = 0.004;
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
