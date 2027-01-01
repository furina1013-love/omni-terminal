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
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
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
        /** 智能圈选出来的容器位置（分区只扫描/管理这些容器；老分区可能为空，首次扫描时补齐）。 */
        public final List<BlockPos> containers = new ArrayList<>();
        public final Map<BlockPos, StorageService.Snapshot> snapshots = new LinkedHashMap<>();
        /** 跨区取物队列（内存保存；到达该分区入口后自动执行）。 */
        public final List<QueuedTake> queue = new ArrayList<>();

        public BlockPos anchor() {
            return new BlockPos(x, y, z);
        }
    }

    public static final class QueuedTake {
        private final ItemStack ref;
        private final int amount;
        private final boolean all;
        private int retries;

        public QueuedTake(ItemStack ref, int amount, boolean all) {
            this.ref = ref;
            this.amount = amount;
            this.all = all;
        }

        public ItemStack ref() { return ref; }
        public int amount() { return amount; }
        public boolean all() { return all; }
        public int retries() { return retries; }
        public void addRetry() { retries++; }
    }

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
        z.containers.addAll(reachableContainers(mc, mc.player.getEyePosition(), effectiveReach(z), OmniConfig.get().zoneSafeMargin));
        ZONES.add(z);
        save(mc);
        return z;
    }

    /** 有效范围上限：自定范围 > 0 时取 min(自定, 创建时的交互上限)，否则用创建时的交互上限。 */
    public static double effectiveReach(Zone z) {
        double custom = OmniConfig.get().zoneCustomReach;
        return custom > 0 ? Math.min(custom, z.reach) : z.reach;
    }

    /** 按锚点眼高和已记录的距离上限重新智能圈选容器（"重圈"按钮）。 */
    public static void reselectContainers(Minecraft mc, Zone z) {
        if (mc.level == null) return;
        Vec3 eye = new Vec3(z.x + 0.5, z.y + 1.62, z.z + 0.5);
        z.containers.clear();
        z.containers.addAll(reachableContainers(mc, eye, effectiveReach(z), OmniConfig.get().zoneSafeMargin));
        z.snapshots.keySet().removeIf(p -> !z.containers.contains(p));
        save(mc);
    }

    /** 分区只收标准储物方块：箱子（含陷坑箱/铜箱）、木桶、潜影盒；熔炉/漏斗/酿造台等不算。 */
    public static boolean isStorageBlock(BlockState state) {
        var b = state.getBlock();
        return b instanceof ChestBlock || b instanceof BarrelBlock || b instanceof ShulkerBoxBlock;
    }

    private static boolean isSecondaryChest(Minecraft mc, BlockPos pos) {
        BlockState state = mc.level.getBlockState(pos);
        if (state.hasProperty(ChestBlock.TYPE) && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            Direction dir = ChestBlock.getConnectedDirection(state);
            if (dir != null && pos.relative(dir).compareTo(pos) < 0) return true;
        }
        return false;
    }

    /**
     * 自动分区：识别玩家 16 格内尚未分到任何分区的容器，按相邻（切比雪夫距离 <= 2）聚成一簇簇容器墙，
     * 为每一簇自动挑选能覆盖最多容器的站立点作为锚点（不一定是玩家当前位置），并把该点能覆盖的容器划入分区。
     * 一簇容器如果一次站不下，会拆成多个分区。返回新建分区数量。
     */
    public static int autoCreateZones(Minecraft mc) {
        if (mc.level == null || mc.player == null) return 0;
        ensureLoaded(mc);
        String w = worldKey(mc);
        String d = dimensionKey(mc);
        Set<BlockPos> used = new HashSet<>();
        for (Zone z : ZONES) {
            if (z.world.equals(w) && z.dimension.equals(d)) used.addAll(z.containers);
        }
        double serverLimit = mc.player.blockInteractionRange() + 1.0;
        double custom = OmniConfig.get().zoneCustomReach;
        double baseLimit = custom > 0 ? Math.min(custom, serverLimit) : serverLimit;
        // 自动分区用完整的有效范围判定（不再扣安全边距），避免"明明一站能全包却拆成两个区"；
        // 站点选择时选覆盖最多、且离容器最"居中"的位置，天然留出余量。
        double limit = Math.max(1.0, baseLimit);
        double limit2 = limit * limit;
        BlockPos origin = mc.player.blockPosition();
        int R = 16;
        List<BlockPos> all = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(origin.offset(-R, -R, -R), origin.offset(R, R, R))) {
            BlockPos pos = p.immutable();
            if (used.contains(pos)) continue;
            if (!(mc.level.getBlockEntity(pos) instanceof Container c) || c.getContainerSize() <= 0) continue;
            if (!isStorageBlock(mc.level.getBlockState(pos))) continue;
            if (isSecondaryChest(mc, pos)) continue;
            all.add(pos);
        }
        // 连通聚类
        List<List<BlockPos>> clusters = new ArrayList<>();
        boolean[] seen = new boolean[all.size()];
        for (int i = 0; i < all.size(); i++) {
            if (seen[i]) continue;
            List<BlockPos> cl = new ArrayList<>();
            Deque<Integer> stack = new ArrayDeque<>();
            stack.push(i);
            seen[i] = true;
            while (!stack.isEmpty()) {
                int idx = stack.pop();
                BlockPos a = all.get(idx);
                cl.add(a);
                for (int j = 0; j < all.size(); j++) {
                    if (seen[j]) continue;
                    BlockPos b = all.get(j);
                    if (Math.abs(a.getX() - b.getX()) <= 2 && Math.abs(a.getY() - b.getY()) <= 2
                            && Math.abs(a.getZ() - b.getZ()) <= 2) {
                        seen[j] = true;
                        stack.push(j);
                    }
                }
            }
            clusters.add(cl);
        }
        int created = 0;
        int nameIdx = zonesFor(mc).size() + 1;
        int ext = (int) Math.ceil(limit) + 1;
        for (List<BlockPos> cl : clusters) {
            if (cl.size() < 2) continue; // 孤立的单个容器不自动成区，避免出现多余分区
            List<BlockPos> remaining = new ArrayList<>(cl);
            int guard = 0;
            while (!remaining.isEmpty() && guard++ < 64) {
                int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
                int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
                for (BlockPos cp : remaining) {
                    minX = Math.min(minX, cp.getX()); maxX = Math.max(maxX, cp.getX());
                    minY = Math.min(minY, cp.getY()); maxY = Math.max(maxY, cp.getY());
                    minZ = Math.min(minZ, cp.getZ()); maxZ = Math.max(maxZ, cp.getZ());
                }
                BlockPos bestPos = null;
                List<BlockPos> bestCovered = null;
                double bestMaxDist = Double.MAX_VALUE;
                double bestSumDist = Double.MAX_VALUE;
                for (BlockPos p : BlockPos.betweenClosed(new BlockPos(minX - ext, minY - ext, minZ - ext),
                        new BlockPos(maxX + ext, maxY + ext, maxZ + ext))) {
                    BlockPos cand = p.immutable();
                    if (!mc.level.isEmptyBlock(cand) || !mc.level.isEmptyBlock(cand.above())) continue;
                    if (mc.level.isEmptyBlock(cand.below())) continue;
                    if (mc.level.getBlockEntity(cand.below()) instanceof Container) continue;
                    Vec3 eye = new Vec3(cand.getX() + 0.5, cand.getY() + 1.62, cand.getZ() + 0.5);
                    List<BlockPos> covered = new ArrayList<>();
                    double sumDist = 0;
                    double maxDist = 0;
                    for (BlockPos cp : remaining) {
                        double dist2 = new AABB(cp).distanceToSqr(eye);
                        if (dist2 < limit2) {
                            covered.add(cp);
                            sumDist += dist2;
                            if (dist2 > maxDist) maxDist = dist2;
                        }
                    }
                    if (covered.isEmpty()) continue;
                    boolean better;
                    if (bestPos == null || covered.size() != bestCovered.size()) {
                        better = bestPos == null || covered.size() > bestCovered.size();
                    } else if (maxDist < bestMaxDist - 1e-6) {
                        better = true;
                    } else if (Math.abs(maxDist - bestMaxDist) <= 1e-6 && sumDist < bestSumDist - 1e-6) {
                        better = true;
                    } else {
                        better = Math.abs(maxDist - bestMaxDist) <= 1e-6 && Math.abs(sumDist - bestSumDist) <= 1e-6
                                && cand.getY() < bestPos.getY();
                    }
                    if (better) {
                        bestPos = cand;
                        bestCovered = covered;
                        bestMaxDist = maxDist;
                        bestSumDist = sumDist;
                    }
                }
                if (bestPos == null) break;
                final BlockPos anchorPos = bestPos;
                List<BlockPos> sorted = new ArrayList<>(bestCovered);
                sorted.sort(Comparator.comparingDouble(p -> p.distSqr(anchorPos)));
                Zone z = new Zone();
                z.id = Long.toHexString(System.nanoTime() ^ (long) (Math.random() * Long.MAX_VALUE));
                z.name = "分区 " + nameIdx++;
                z.world = w;
                z.dimension = d;
                z.color = COLORS[nextColor++ % COLORS.length];
                z.x = anchorPos.getX();
                z.y = anchorPos.getY();
                z.z = anchorPos.getZ();
                z.reach = serverLimit;
                z.containers.addAll(sorted);
                ZONES.add(z);
                remaining.removeAll(bestCovered);
                created++;
            }
        }
        if (created > 0) save(mc);
        return created;
    }

    /**
     * 与服务端 UseItemOn 校验完全一致的判定（AABB 到眼睛距离 < 交互上限），再减安全边距：
     * 只圈选距离 <= reach - margin 的容器，保证站在锚点稍微挪动也还能打开。
     */
    public static List<BlockPos> reachableContainers(Minecraft mc, Vec3 eye, double reach, double margin) {
        List<BlockPos> out = new ArrayList<>();
        if (mc.level == null) return out;
        double limit = Math.max(1.0, reach - Math.max(0.0, margin));
        double limit2 = limit * limit;
        BlockPos center = new BlockPos((int) Math.floor(eye.x), (int) Math.floor(eye.y), (int) Math.floor(eye.z));
        int r = (int) Math.ceil(reach) + 1;
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-r, -r, -r), center.offset(r, r, r))) {
            BlockPos pos = p.immutable();
            if (!(mc.level.getBlockEntity(pos) instanceof Container container)) continue;
            if (container.getContainerSize() <= 0) continue;
            BlockState state = mc.level.getBlockState(pos);
            if (!isStorageBlock(state)) continue;
            if (new AABB(pos).distanceToSqr(eye) >= limit2) continue;
            if (state.hasProperty(ChestBlock.TYPE) && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
                Direction dir = ChestBlock.getConnectedDirection(state);
                if (dir != null && pos.relative(dir).compareTo(pos) < 0) continue;
            }
            out.add(pos);
        }
        out.sort(java.util.Comparator.comparingDouble(p -> p.distSqr(center)));
        return out;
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
                JsonArray ca = o.getAsJsonArray("containers");
                if (ca != null) {
                    for (JsonElement ce : ca) {
                        try {
                            JsonArray a = ce.getAsJsonArray();
                            if (a != null && a.size() == 3) {
                                z.containers.add(new BlockPos(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()));
                            }
                        } catch (Exception ignored) {
                        }
                    }
                }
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
                if (z.containers.isEmpty() && mc.level != null) {
                    // 老版本分区没有容器列表：按锚点眼高与记录的距离补齐一次
                    Vec3 eye = new Vec3(z.x + 0.5, z.y + 1.62, z.z + 0.5);
                    z.containers.addAll(reachableContainers(mc, eye, effectiveReach(z), 0.0));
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
        if (!savePending || mc.level == null) return;
        long now = System.currentTimeMillis();
        if (now - lastSaveAt < 1500) return;
        savePending = false;
        lastSaveAt = now;
        save(mc);
    }

    public static void save(Minecraft mc) {
        if (mc.level == null) return; // 没有世界时无法序列化物品，避免把快照写空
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
            JsonArray cArr = new JsonArray();
            for (BlockPos p : z.containers) {
                JsonArray a = new JsonArray();
                a.add(p.getX());
                a.add(p.getY());
                a.add(p.getZ());
                cArr.add(a);
            }
            o.add("containers", cArr);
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
