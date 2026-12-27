package com.omniterm;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * 分区存储：每个分区 = 一个"入口锚点"（站立点）+ 创建时的交互距离 + 该分区的容器缓存 + 跨区取物队列。
 * 数据保存在 config/omni-terminal-zones.json，按存档/服务器与维度隔离。
 */
public final class ZoneStore {
    public static final class Zone {
        public String id = "";
        public String name = "";
        public String world = "";
        public String dimension = "";
        public int color = 0x4A90D9;
        public int x, y, z;
        /** 创建分区时的交互距离上限（眼到方块包围盒，来自 blockInteractionRange + 1.0）。 */
        public double reach = 5.5;
        public long lastScan = 0;
        public final Map<BlockPos, StorageService.Snapshot> snapshots = new LinkedHashMap<>();
        /** 跨区取物队列（内存保存；到达该分区入口后自动执行）。 */
        public final List<QueuedTake> queue = new ArrayList<>();

        public BlockPos anchor() {
            return new BlockPos(x, y, z);
        }
    }

    public record QueuedTake(ItemStack ref, int amount, boolean all) {}

    private static final List<Zone> ZONES = new ArrayList<>();
    private static final int[] COLORS = {
            0x4A90D9, 0x7FD17F, 0xE6C07B, 0xD17F7F, 0xB07FD1,
            0x7FD1D1, 0xD17FB8, 0x9CDCFE, 0xC0C0C0, 0xFFD36E
    };
    private static boolean loaded;
    private static int nextColor;
    private static boolean savePending;
    private static long lastSaveAt;

    private ZoneStore() {}

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("omni-terminal-zones.json");
    }

    public static String worldKey(Minecraft mc) {
        if (mc.hasSingleplayerServer() && mc.getSingleplayerServer() != null) {
            return "sp:" + mc.getSingleplayerServer().getWorldData().getLevelName();
        }
        return "mp:" + (mc.getCurrentServer() != null ? mc.getCurrentServer().ip : "unknown");
    }

    public static String dimensionKey(Minecraft mc) {
        return mc.level == null ? "" : mc.level.dimension().identifier().toString();
    }

    public static List<Zone> zones() {
        return ZONES;
    }

    public static List<Zone> zonesFor(Minecraft mc) {
        if (mc.level == null) return List.of();
        ensureLoaded(mc);
        String w = worldKey(mc);
        String d = dimensionKey(mc);
        List<Zone> out = new ArrayList<>();
        for (Zone z : ZONES) {
            if (z.world.equals(w) && z.dimension.equals(d)) out.add(z);
        }
        return out;
    }

    public static Zone findById(String id) {
        for (Zone z : ZONES) {
            if (z.id.equals(id)) return z;
        }
        return null;
    }

    /** 玩家当前所在的分区：与锚点距离 2.5 格以内。 */
    public static Zone activeAt(Minecraft mc) {
        if (mc.player == null) return null;
        Vec3 p = mc.player.position();
        Zone best = null;
        double bestD = 2.5 * 2.5;
        for (Zone z : zonesFor(mc)) {
            double dx = p.x - (z.x + 0.5);
            double dy = p.y - z.y;
            double dz = p.z - (z.z + 0.5);
            double d = dx * dx + dy * dy + dz * dz;
            if (d <= bestD) {
                bestD = d;
                best = z;
            }
        }
        return best;
    }

    public static Zone create(Minecraft mc, String name) {
        if (mc.player == null || mc.level == null) return null;
        ensureLoaded(mc);
        BlockPos pos = mc.player.blockPosition();
        Zone z = new Zone();
        z.id = Long.toHexString(System.nanoTime() ^ (long) (Math.random() * Long.MAX_VALUE));
        z.name = name == null || name.isBlank() ? "分区 " + (zonesFor(mc).size() + 1) : name.trim();
        z.world = worldKey(mc);
        z.dimension = dimensionKey(mc);
        z.color = COLORS[nextColor++ % COLORS.length];
        z.x = pos.getX();
        z.y = pos.getY();
        z.z = pos.getZ();
        z.reach = mc.player.blockInteractionRange() + 1.0;
        ZONES.add(z);
        save(mc);
        return z;
    }

    public static void delete(Minecraft mc, Zone z) {
        ZONES.remove(z);
        save(mc);
    }

    public static void ensureLoaded(Minecraft mc) {
        if (loaded) return;
        loaded = true;
        Path p = file();
        if (!Files.exists(p)) return;
        try (Reader r = Files.newBufferedReader(p, StandardCharsets.UTF_8)) {
            JsonObject root = JsonParser.parseReader(r).getAsJsonObject();
            JsonArray arr = root.getAsJsonArray("zones");
            if (arr == null) return;
            RegistryOps<JsonElement> ops = ops(mc);
            for (JsonElement el : arr) {
                JsonObject o = el.getAsJsonObject();
                Zone z = new Zone();
                z.id = str(o, "id", "");
                z.name = str(o, "name", "分区");
                z.world = str(o, "world", "");
                z.dimension = str(o, "dimension", "");
                z.color = o.has("color") ? o.get("color").getAsInt() : 0x4A90D9;
                z.x = o.has("x") ? o.get("x").getAsInt() : 0;
                z.y = o.has("y") ? o.get("y").getAsInt() : 0;
                z.z = o.has("z") ? o.get("z").getAsInt() : 0;
                z.reach = o.has("reach") ? o.get("reach").getAsDouble() : 5.5;
                z.lastScan = o.has("lastScan") ? o.get("lastScan").getAsLong() : 0;
                JsonObject snaps = o.getAsJsonObject("snapshots");
                if (snaps != null && ops != null) {
                    for (Map.Entry<String, JsonElement> e : snaps.entrySet()) {
                        String[] xyz = e.getKey().split(",");
                        if (xyz.length != 3) continue;
                        try {
                            BlockPos pos = new BlockPos(Integer.parseInt(xyz[0]), Integer.parseInt(xyz[1]), Integer.parseInt(xyz[2]));
                            JsonObject so = e.getValue().getAsJsonObject();
                            String label = str(so, "label", "");
                            List<ItemStack> slots = new ArrayList<>();
                            JsonArray sa = so.getAsJsonArray("slots");
                            if (sa != null) {
                                for (JsonElement se : sa) {
                                    ItemStack st = ItemStack.CODEC.parse(ops, JsonParser.parseString(se.getAsString())).result().orElse(ItemStack.EMPTY);
                                    slots.add(st);
                                }
                            }
                            z.snapshots.put(pos, new StorageService.Snapshot(pos, slots, label));
                        } catch (Exception ignored) {
                        }
                    }
                }
                ZONES.add(z);
                nextColor++;
            }
        } catch (Exception e) {
            OmniTerminal.LOGGER.warn("Failed to load zones: {}", e.toString());
        }
    }

    private static String str(JsonObject o, String key, String def) {
        return o.has(key) ? o.get(key).getAsString() : def;
    }

    private static RegistryOps<JsonElement> ops(Minecraft mc) {
        if (mc.level == null) return null;
        return RegistryOps.create(JsonOps.INSTANCE, mc.level.registryAccess());
    }

    /** 高频操作（扫描/拿取/存入每个容器）只标记需要保存，由 tick 合并写盘，避免反复整文件序列化。 */
    public static void requestSave(Minecraft mc) {
        savePending = true;
    }

    public static void tickSave(Minecraft mc) {
        if (!savePending) return;
        long now = System.currentTimeMillis();
        if (now - lastSaveAt < 1500) return;
        savePending = false;
        lastSaveAt = now;
        save(mc);
    }

    public static void save(Minecraft mc) {
        RegistryOps<JsonElement> ops = ops(mc);
        JsonObject root = new JsonObject();
        JsonArray arr = new JsonArray();
        for (Zone z : ZONES) {
            JsonObject o = new JsonObject();
            o.addProperty("id", z.id);
            o.addProperty("name", z.name);
            o.addProperty("world", z.world);
            o.addProperty("dimension", z.dimension);
            o.addProperty("color", z.color);
            o.addProperty("x", z.x);
            o.addProperty("y", z.y);
            o.addProperty("z", z.z);
            o.addProperty("reach", z.reach);
            o.addProperty("lastScan", z.lastScan);
            JsonObject snaps = new JsonObject();
            if (ops != null) {
                for (Map.Entry<BlockPos, StorageService.Snapshot> e : z.snapshots.entrySet()) {
                    BlockPos p = e.getKey();
                    JsonObject so = new JsonObject();
                    so.addProperty("label", e.getValue().label());
                    JsonArray sa = new JsonArray();
                    for (ItemStack st : e.getValue().slots()) {
                        try {
                            JsonElement je = ItemStack.CODEC.encodeStart(ops, st).result().orElse(null);
                            if (je != null) sa.add(je.toString());
                        } catch (Exception ignored) {
                        }
                    }
                    so.add("slots", sa);
                    snaps.add(p.getX() + "," + p.getY() + "," + p.getZ(), so);
                }
            }
            o.add("snapshots", snaps);
            arr.add(o);
        }
        root.add("zones", arr);
        try {
            Path p = file();
            if (p.getParent() != null) Files.createDirectories(p.getParent());
            try (Writer w = Files.newBufferedWriter(p, StandardCharsets.UTF_8)) {
                w.write(root.toString());
            }
        } catch (Exception e) {
            OmniTerminal.LOGGER.warn("Failed to save zones: {}", e.toString());
        }
    }
}
