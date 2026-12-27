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
                double r = z.reach;
                double x1 = cx - r, x2 = cx + r, y1 = cy - r, y2 = cy + r, z1 = cz - r, z2 = cz + r;
                int cr = (z.color >> 16) & 0xFF;
                int cg = (z.color >> 8) & 0xFF;
                int cb = z.color & 0xFF;
                // 底面 4 条
                line(vc, pose, x1, y1, z1, x2, y1, z1, cr, cg, cb);
                line(vc, pose, x2, y1, z1, x2, y1, z2, cr, cg, cb);
                line(vc, pose, x2, y1, z2, x1, y1, z2, cr, cg, cb);
                line(vc, pose, x1, y1, z2, x1, y1, z1, cr, cg, cb);
                // 顶面 4 条
                line(vc, pose, x1, y2, z1, x2, y2, z1, cr, cg, cb);
                line(vc, pose, x2, y2, z1, x2, y2, z2, cr, cg, cb);
                line(vc, pose, x2, y2, z2, x1, y2, z2, cr, cg, cb);
                line(vc, pose, x1, y2, z2, x1, y2, z1, cr, cg, cb);
                // 竖边 4 条
                line(vc, pose, x1, y1, z1, x1, y2, z1, cr, cg, cb);
                line(vc, pose, x2, y1, z1, x2, y2, z1, cr, cg, cb);
                line(vc, pose, x2, y1, z2, x2, y2, z2, cr, cg, cb);
                line(vc, pose, x1, y1, z2, x1, y2, z2, cr, cg, cb);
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
        vc.addVertex(pose, (float) x, (float) y, (float) z).setColor(r, g, b, 230).setNormal(pose, 1.0f, 0.0f, 0.0f).setLineWidth(2.0f);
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
