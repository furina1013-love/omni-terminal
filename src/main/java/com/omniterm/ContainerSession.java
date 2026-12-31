package com.omniterm;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 一次"后台打开一个容器/工作台"的会话：发 useItemOn → 等服务端打开菜单（由 mixin 接管，
 * 不显示原版界面）→ 等内容同步 → 交给任务读取/点击 → 关闭。
 */
public final class ContainerSession {
    public enum Phase { NEW, WAIT_OPEN, WAIT_SYNC, SYNCED, CLOSED, FAILED }

    private final BlockPos pos;
    private final long timeoutMs;
    private Phase phase = Phase.NEW;
    private long startedAt;
    private AbstractContainerMenu menu;
    private boolean synced;
    private String failure;

    public ContainerSession(BlockPos pos, long timeoutMs) {
        this.pos = pos;
        this.timeoutMs = timeoutMs;
    }

    public BlockPos pos() { return pos; }
    public Phase phase() { return phase; }
    public String failure() { return failure; }
    public AbstractContainerMenu menu() { return menu; }
    public boolean matches(int containerId) { return menu != null && menu.containerId == containerId; }

    public void start(Minecraft mc) {
        LocalPlayer player = mc.player;
        startedAt = System.currentTimeMillis();
        StorageService.get().noteOpenAttempt();
        phase = Phase.WAIT_OPEN;
        Vec3 eye = player.getEyePosition();
        Vec3 center = Vec3.atCenterOf(pos);
        Direction face = Direction.getNearest((int) Math.round(eye.x - center.x), (int) Math.round(eye.y - center.y),
                (int) Math.round(eye.z - center.z), Direction.UP);
        Vec3 hit = center.add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
        mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, new BlockHitResult(hit, face, pos, false));
    }

    /** 由 MenuScreensMixin 调用：把服务端发来的菜单类型建成菜单对象挂到玩家身上，不建界面。 */
    public boolean claim(Minecraft mc, MenuType<?> type, int containerId) {
        if (phase != Phase.WAIT_OPEN || menu != null || mc.player == null) return false;
        AbstractContainerMenu created = type.create(containerId, mc.player.getInventory());
        if (created == null) return false;
        menu = created;
        mc.player.containerMenu = created;
        synced = false;
        phase = Phase.WAIT_SYNC;
        return true;
    }

    public void onContentSynced(int containerId) {
        if (menu != null && menu.containerId == containerId) synced = true;
    }

    public void tick() {
        if (phase == Phase.WAIT_SYNC && synced) {
            phase = Phase.SYNCED;
            return;
        }
        if ((phase == Phase.WAIT_OPEN || phase == Phase.WAIT_SYNC)
                && System.currentTimeMillis() - startedAt > timeoutMs) {
            failure = phase == Phase.WAIT_OPEN ? "容器没有打开" : "容器内容没有同步";
            phase = Phase.FAILED;
        }
    }

    public boolean onServerClosed(Minecraft mc) {
        if (menu == null) return false;
        detach(mc);
        if (phase == Phase.WAIT_SYNC || phase == Phase.SYNCED) {
            failure = "服务端关闭了菜单";
            phase = Phase.FAILED;
        }
        return true;
    }

    public void close(Minecraft mc) {
        if (menu != null) {
            int id = menu.containerId;
            detach(mc);
            if (mc.player != null) {
                mc.player.connection.send(new ServerboundContainerClosePacket(id));
            }
            StorageService.get().markClosed(id);
        }
        if (phase != Phase.FAILED) phase = Phase.CLOSED;
    }

    public void abort(Minecraft mc) {
        close(mc);
        if (phase != Phase.CLOSED) phase = Phase.FAILED;
    }

    private void detach(Minecraft mc) {
        if (menu != null && mc.player != null && mc.player.containerMenu == menu) {
            mc.player.containerMenu = mc.player.inventoryMenu;
        }
        menu = null;
    }

    public static int containerSlots(AbstractContainerMenu menu) {
        return Math.max(0, menu.slots.size() - 36);
    }

    public static List<ItemStack> copyContainerSlots(AbstractContainerMenu menu) {
        int n = containerSlots(menu);
        List<ItemStack> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(menu.slots.get(i).getItem().copy());
        return out;
    }
}
