package com.omniterm;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import red.jackf.chesttracker.api.memory.Memory;
import red.jackf.chesttracker.api.memory.MemoryBank;
import red.jackf.chesttracker.api.memory.MemoryBankAccess;
import red.jackf.chesttracker.api.providers.MemoryBuilder;

/**
 * 可选的 Chest Tracker（箱子追踪）桥接：仅在装有 chesttracker 模组时加载。
 * 开启"共享缓存"后：扫描时优先读取箱子追踪的记忆作为容器内容；本模组打开容器读到的新内容也会写回箱子追踪。
 */
final class ChestTrackerBridge {
    private ChestTrackerBridge() {}

    /** 读取箱子追踪里该坐标的记忆；没有记录或未加载时返回 null。 */
    static List<ItemStack> readMemory(Minecraft mc, BlockPos pos) {
        try {
            if (mc.level == null) return null;
            Optional<MemoryBank> bank = MemoryBankAccess.INSTANCE.getLoaded();
            if (bank.isEmpty()) return null;
            Optional<Memory> mem = bank.get().getMemory(mc.level.dimension().identifier(), pos);
            if (mem.isEmpty()) return null;
            List<ItemStack> out = new ArrayList<>();
            for (ItemStack st : mem.get().items()) out.add(st.copy());
            return out;
        } catch (Throwable t) {
            return null;
        }
    }

    /** 把容器内容写入箱子追踪的记忆。 */
    static void writeMemory(Minecraft mc, BlockPos pos, List<ItemStack> items) {
        try {
            if (mc.level == null) return;
            Optional<MemoryBank> bank = MemoryBankAccess.INSTANCE.getLoaded();
            if (bank.isEmpty()) return;
            List<ItemStack> copy = new ArrayList<>();
            for (ItemStack st : items) copy.add(st.copy());
            Memory memory = MemoryBuilder.create(copy)
                    .inContainer(mc.level.getBlockState(pos).getBlock())
                    .build();
            bank.get().addMemory(mc.level.dimension().identifier(), pos, memory);
        } catch (Throwable t) {
            // 箱子追踪版本不匹配等情况：静默忽略，不影响本模组功能
        }
    }
}
