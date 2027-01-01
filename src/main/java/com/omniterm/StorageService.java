package com.omniterm;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.recipebook.RecipeCollection;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.crafting.display.RecipeDisplayEntry;
import net.minecraft.world.item.crafting.display.RecipeDisplayId;
import net.minecraft.world.item.crafting.display.ShapedCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.ShapelessCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 客户端存储服务：负责扫描附近容器、维护物品索引、执行拿取与合成任务。
 * 所有操作都通过原版交互（useItemOn + 容器点击）完成，不需要服务端安装本模组。
 */
public final class StorageService {
    private static final StorageService INSTANCE = new StorageService();
    public static StorageService get() { return INSTANCE; }

    public enum Mode { IDLE, SCANNING, TAKING, DEPOSITING, CRAFTING }

    public record Snapshot(BlockPos pos, List<ItemStack> slots, String label) {}
    public record ItemEntry(ItemStack icon, Component name, long total, int containers, String searchText, boolean favorite) {}
    public record RecipeEntry(RecipeDisplayId id, ItemStack result, List<Ingredient> requirements, boolean craftable) {}
    public record RecipeGroup(ItemStack result, List<RecipeEntry> variants, boolean favorite) {}
    private record Click(int slot, int button, ContainerInput input) {}

    private static int sessionTimeoutMs() { return OmniConfig.get().openTimeoutMs; }
    private static final int CLICKS_PER_TICK = 48;

    private Mode mode = Mode.IDLE;
    private String status = "就绪";
    private int scanProgress;
    private int scanTotal;

    private final Map<BlockPos, Snapshot> snapshots = new LinkedHashMap<>();
    private final List<ItemEntry> items = new ArrayList<>();
    private List<RecipeEntry> recipes = new ArrayList<>();
    private List<RecipeGroup> recipeGroups = new ArrayList<>();

    private ContainerSession session;
    private int lastClosedId = -1;
    /** 物品（物品+组件）最近一次从哪个容器拿出来的，用于"哪里拿的放回哪里"。 */
    private final java.util.List<Origin> origins = new java.util.ArrayList<>();

    private record Origin(ItemStack ref, BlockPos pos) {}
    private long lastClosedAt;

    private boolean quickShulker;
    private BlockPos craftingTablePos;

    // 扫描
    private Deque<BlockPos> pendingScan = new ArrayDeque<>();

    // 拿取
    private ItemStack takeRef = ItemStack.EMPTY;
    private long takeRemaining;
    private boolean takeAll;
    private boolean takeFull;
    private boolean takeJobActive;
    private boolean settling;
    private int settleTicks;
    private long takeMoved;
    private long takeBefore;
    private final Deque<Click> clicks = new ArrayDeque<>();
    private final Deque<BlockPos> takeQueue = new ArrayDeque<>();

    private net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> lastDimension;
    private ItemStack pendingPickupRef = ItemStack.EMPTY;
    private final Deque<Runnable> pendingRequests = new ArrayDeque<>();
    private ZoneStore.Zone activeZone;
    private Runnable afterScanAction;
    public record GlobalItem(ItemStack icon, Component name, long total, String zones, String primaryZoneId, String searchText, boolean favorite) {}
    public record ContainerEntry(BlockPos pos, String label, ItemStack icon, int itemCount, int slots, double dist, String note) {}
    public record LogEntry(long time, String kind, ItemStack ref, long count, BlockPos pos) {}

    // 存入（背包 → 容器）
    private ItemStack depositRef;
    private long depositRemaining;
    private boolean depositAll;
    private int depositInvIndex = -1;
    private boolean depositJobActive;
    private long depositMoved;
    private long depositBefore;
    private final Deque<BlockPos> depositQueue = new ArrayDeque<>();

    // 合成
    private int craftStep;
    private int craftIterations;
    private int craftTarget;
    private int craftTaken;
    private int craftSettle;
    private int craftEmptyTicks;
    private long craftDeadline;
    private boolean craftUseMax;
    private RecipeDisplayId craftRecipeId;
    private Deque<Map.Entry<Item, Integer>> craftPlan;
    private ItemStack craftOutputRef = ItemStack.EMPTY;
    private long craftedBefore;
    private long lastContainerPacketAt;
    private long settleStartAt;
    private long lastOpenAttemptAt;
    private boolean recipesDirty;
    private Minecraft dirtyMc;
    private boolean craftCollectStarted;
    private boolean craftReplaced;
    private ZoneStore.QueuedTake queueRetry;
    private ZoneStore.Zone queueRetryZone;
    private BlockPos selectedContainer;
    private BlockPos hoveredContainer;
    private final List<LogEntry> opLog = new ArrayList<>();
    private String aggCacheQuery;
    private long aggCacheAt;
    private List<GlobalItem> aggCacheGlobal;
    private List<GlobalItem> aggCacheOther;
    private long containerCacheAt;
    private List<ContainerEntry> containerCache;
    private final List<LogEntry> lastDepositEntries = new ArrayList<>();
    private String locateZoneId;
    private ItemStack locateItem = ItemStack.EMPTY;
    private long lastAutoScanAt;
    private String matchCacheQuery;
    private Set<BlockPos> matchCacheSet = Set.of();
    private long matchCacheAt;
    private Set<BlockPos> scanKeep = new HashSet<>();
    private final Map<Item, Integer> craftCollectTotals = new LinkedHashMap<>();
    private final Map<Item, Integer> craftCollectNeed = new LinkedHashMap<>();
    private final Deque<BlockPos> craftCollectQueue = new ArrayDeque<>();

    private StorageService() {}

    // ------------------------------------------------------------------ getters

    public Mode mode() { return mode; }
    public String status() { return status; }
    public int scanProgress() { return scanProgress; }
    public int scanTotal() { return scanTotal; }
    public boolean isQuickShulker() { return quickShulker; }
    public boolean hasCraftingTable() { return craftingTablePos != null; }
    public List<ItemEntry> items() { return items; }
    public List<RecipeEntry> recipes() { return recipes; }
    public List<RecipeGroup> recipeGroups() { return recipeGroups; }

    public List<ItemEntry> filteredItems(String query) {
        String[] tokens = tokens(query);
        List<ItemEntry> out = new ArrayList<>();
        for (ItemEntry e : items) {
            if (matchesQuery(tokens, e.searchText(), e.total(), true)) out.add(e);
        }
        sortEntries(out, ItemEntry::favorite, ItemEntry::total, ItemEntry::name);
        return out;
    }

    private <T> void sortEntries(List<T> out, java.util.function.Function<T, Boolean> fav,
                                 java.util.function.ToLongFunction<T> total,
                                 java.util.function.Function<T, Component> name) {
        int mode = OmniConfig.get().sortMode;
        out.sort((a, b) -> {
            boolean fa = fav.apply(a);
            boolean fb = fav.apply(b);
            if (fa != fb) return fa ? -1 : 1;
            if (mode == 1) return Long.compare(total.applyAsLong(b), total.applyAsLong(a));
            if (mode == 2) return Long.compare(total.applyAsLong(a), total.applyAsLong(b));
            return name.apply(a).getString().compareToIgnoreCase(name.apply(b).getString());
        });
    }

    public static String favKey(ItemStack st) {
        return BuiltInRegistries.ITEM.getKey(st.getItem()) + "|" + st.getComponentsPatch();
    }

    public boolean isFavorite(ItemStack st) {
        return st != null && !st.isEmpty() && OmniConfig.get().favorites.contains(favKey(st));
    }

    public void toggleFavorite(ItemStack st) {
        if (st == null || st.isEmpty()) return;
        String k = favKey(st);
        java.util.List<String> list = OmniConfig.get().favorites;
        if (!list.remove(k)) list.add(k);
        OmniConfig.save();
        rebuildItems();
        invalidateCaches();
    }

    public boolean isRecipeFavorite(ItemStack result) {
        return result != null && !result.isEmpty()
                && OmniConfig.get().favoriteRecipes.contains(BuiltInRegistries.ITEM.getKey(result.getItem()).toString());
    }

    public void toggleRecipeFavorite(ItemStack result) {
        if (result == null || result.isEmpty()) return;
        String id = BuiltInRegistries.ITEM.getKey(result.getItem()).toString();
        java.util.List<String> list = OmniConfig.get().favoriteRecipes;
        if (!list.remove(id)) list.add(id);
        OmniConfig.save();
        recipesDirty = true;
        dirtyMc = Minecraft.getInstance();
    }

    public List<RecipeGroup> filteredRecipeGroups(String query) {
        ensureRecipes();
        String[] tokens = tokens(query);
        boolean onlyCraftable = OmniConfig.get().craftableOnly;
        List<RecipeGroup> out = new ArrayList<>();
        for (RecipeGroup g : recipeGroups) {
            String name = g.result().getHoverName().getString().toLowerCase(Locale.ROOT);
            String id = BuiltInRegistries.ITEM.getKey(g.result().getItem()).toString().toLowerCase(Locale.ROOT);
            if (!matchesQuery(tokens, name + " " + id, 0, false)) continue;
            if (onlyCraftable) {
                boolean any = false;
                for (RecipeEntry v : g.variants()) {
                    if (v.craftable()) { any = true; break; }
                }
                if (!any) continue;
            }
            out.add(g);
        }
        sortEntries(out, RecipeGroup::favorite, g -> 0L, g -> g.result().getHoverName());
        return out;
    }

    private void ensureRecipes() {
        if (recipesDirty) {
            recipesDirty = false;
            if (dirtyMc != null) rebuildRecipes(dirtyMc);
        }
    }

    private void markRecipesDirty(Minecraft mc) {
        recipesDirty = true;
        dirtyMc = mc;
    }

    public List<RecipeEntry> filteredRecipes(String query) {
        ensureRecipes();
        String[] tokens = tokens(query);
        List<RecipeEntry> out = new ArrayList<>();
        for (RecipeEntry r : recipes) {
            String name = r.result().getHoverName().getString().toLowerCase(Locale.ROOT);
            String id = BuiltInRegistries.ITEM.getKey(r.result().getItem()).toString().toLowerCase(Locale.ROOT);
            if (matches(tokens, name, id)) out.add(r);
        }
        return out;
    }

    private static String[] tokens(String query) {
        if (query == null) return new String[0];
        String q = query.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return new String[0];
        return q.split("\\s+");
    }

    private static boolean matches(String[] tokens, String name, String id) {
        for (String t : tokens) {
            if (!name.contains(t) && !id.contains(t)) return false;
        }
        return true;
    }

    /** 支持数量筛选语法：>N >=N <N <=N =N；其它词按文本匹配。 */
    private static boolean matchesQuery(String[] tokens, String text, long total, boolean useNumeric) {
        for (String t : tokens) {
            if (useNumeric && (t.startsWith(">") || t.startsWith("<") || t.startsWith("="))) {
                try {
                    boolean ok;
                    if (t.startsWith(">=")) ok = total >= Long.parseLong(t.substring(2));
                    else if (t.startsWith("<=")) ok = total <= Long.parseLong(t.substring(2));
                    else if (t.startsWith(">")) ok = total > Long.parseLong(t.substring(1));
                    else if (t.startsWith("<")) ok = total < Long.parseLong(t.substring(1));
                    else ok = total == Long.parseLong(t.substring(1));
                    if (!ok) return false;
                    continue;
                } catch (NumberFormatException ignored) {
                    // 不是数字，按普通文本处理
                }
            }
            if (!text.contains(t)) return false;
        }
        return true;
    }

    // ------------------------------------------------------------------ tick

    public void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null) {
            if (activeZone != null && !snapshots.isEmpty()) {
                // 离开世界前把当前快照回写到分区对象（内存），避免丢数据
                activeZone.snapshots.clear();
                activeZone.snapshots.putAll(snapshots);
            }
            if (!snapshots.isEmpty() || !items.isEmpty()) {
                snapshots.clear();
                items.clear();
                recipes = new ArrayList<>();
                recipeGroups = new ArrayList<>();
                origins.clear();
            }
            lastDimension = null;
            reset();
            return;
        }
        var dim = mc.level.dimension();
        if (lastDimension != null && !lastDimension.equals(dim)) {
            if (mode != Mode.IDLE) cancel(mc); // 换维度先终止正在进行的任务，避免半途写错分区
            snapshots.clear();
            items.clear();
            recipes = new ArrayList<>();
            recipeGroups = new ArrayList<>();
            origins.clear();
        }
        lastDimension = dim;
        updateActiveZone(mc);
        ZoneStore.tickSave(mc);
        if (mode == Mode.IDLE) {
            if (!pendingRequests.isEmpty()) {
                pendingRequests.poll().run();
                return;
            }
            processQueue(mc);
            if (mode == Mode.IDLE) maybeAutoRescan(mc);
            return;
        }
        if (session != null) session.tick();
        switch (mode) {
            case SCANNING -> tickScan(mc);
            case TAKING -> tickTake(mc);
            case DEPOSITING -> tickDeposit(mc);
            case CRAFTING -> tickCraft(mc);
            default -> { }
        }
    }

    private void reset() {
        session = null;
        clicks.clear();
        takeQueue.clear();
        depositQueue.clear();
        pendingScan.clear();
        takeJobActive = false;
        depositJobActive = false;
        settling = false;
        craftPlan = null;
        craftCollectStarted = false;
        craftReplaced = false;
        craftCollectQueue.clear();
        craftCollectNeed.clear();
        craftCollectTotals.clear();
        pendingPickupRef = ItemStack.EMPTY;
        pendingRequests.clear();
        activeZone = null;
        afterScanAction = null;
        queueRetry = null;
        mode = Mode.IDLE;
        status = "就绪";
    }

    public void cancel(Minecraft mc) {
        if (session != null) {
            session.abort(mc);
            session = null;
        }
        clicks.clear();
        takeQueue.clear();
        depositQueue.clear();
        pendingScan.clear();
        takeJobActive = false;
        depositJobActive = false;
        settling = false;
        craftPlan = null;
        craftCollectStarted = false;
        craftReplaced = false;
        craftCollectQueue.clear();
        craftCollectNeed.clear();
        craftCollectTotals.clear();
        pendingPickupRef = ItemStack.EMPTY;
        pendingRequests.clear();
        afterScanAction = null;
        queueRetry = null;
        queueRetryZone = null;
        mode = Mode.IDLE;
        status = "已取消";
    }

    // ------------------------------------------------------------------ 扫描

    /** 打开终端时调用：rescanOnOpen=false 且有缓存时直接复用缓存，不遍历容器。 */
    public void startScan(Minecraft mc) {
        if (mode != Mode.IDLE || mc.player == null || mc.level == null) return;
        updateActiveZone(mc);
        quickShulker = FabricLoader.getInstance().isModLoaded("quickshulker");
        detectCraftingTable(mc);
        if (!OmniConfig.get().rescanOnOpen && !snapshots.isEmpty()) {
            rebuildItems();
            markRecipesDirty(mc);
            status = "缓存 " + snapshots.size() + " 个容器（点重新扫描刷新）";
            return;
        }
        beginScan(mc);
    }

    /** 强制重新遍历附近容器（"重新扫描"按钮）。 */
    public void forceRescan(Minecraft mc) {
        if (mode != Mode.IDLE || mc.player == null || mc.level == null) return;
        updateActiveZone(mc);
        quickShulker = FabricLoader.getInstance().isModLoaded("quickshulker");
        beginScan(mc);
    }

    private void beginScan(Minecraft mc) {
        // 重新扫描时保留旧快照，逐容器覆盖，不再先清空列表（避免物品"消失又出现"的闪烁）
        recipes = new ArrayList<>();
        recipeGroups = new ArrayList<>();
        recipesDirty = false;
        List<BlockPos> candidates = new ArrayList<>();
        Set<BlockPos> keep = new HashSet<>();
        if (activeZone != null && !activeZone.containers.isEmpty()) {
            // 分区只扫描智能圈选的容器；暂时够不到的容器保留旧缓存，不丢数据
            LocalPlayer player = mc.player;
            for (BlockPos pos : activeZone.containers) {
                if (!(mc.level.getBlockEntity(pos) instanceof Container container) || container.getContainerSize() <= 0) continue;
                keep.add(pos);
                if (!player.isWithinBlockInteractionRange(pos, 1.0)) continue;
                candidates.add(pos);
            }
            BlockPos origin = player.blockPosition();
            candidates.sort(Comparator.comparingDouble(p -> origin.distSqr(p)));
        } else {
            candidates = findContainers(mc);
            keep.addAll(candidates);
            if (activeZone != null) {
                activeZone.containers.clear();
                activeZone.containers.addAll(candidates);
                ZoneStore.requestSave(mc);
            }
        }
        scanKeep = keep;
        pendingScan = new ArrayDeque<>();
        boolean share = shareChestTracker();
        for (BlockPos pos : candidates) {
            if (share) {
                List<ItemStack> cached = ChestTrackerBridge.readMemory(mc, pos);
                if (cached != null) {
                    snapshots.put(pos, new Snapshot(pos, cached,
                            mc.level.getBlockState(pos).getBlock().getName().getString()));
                    continue;
                }
            }
            pendingScan.add(pos);
        }
        scanTotal = candidates.size();
        scanProgress = candidates.size() - pendingScan.size();
        status = "扫描中 " + scanProgress + "/" + scanTotal;
        detectCraftingTable(mc);
        rebuildItems();
        rebuildRecipes(mc);
        mode = Mode.SCANNING;
    }

    /**
     * 扫描范围与交互距离同步：服务端 UseItemOn 校验的是 isWithinBlockInteractionRange(pos, 1.0)，
     * 即 眼到方块包围盒距离 < blockInteractionRange + 1.0。respectInteractionRange=true 时直接复用它。
     * scanRadius=0 表示跟随交互距离；>0 时作为额外上限。
     */
    private static boolean withinScanRange(LocalPlayer player, BlockPos pos) {
        OmniConfig c = OmniConfig.get();
        if (c.respectInteractionRange) {
            if (!player.isWithinBlockInteractionRange(pos, 1.0)) return false;
            if (c.scanRadius > 0) {
                double d = new AABB(pos).inflate(0.05).distanceToSqr(player.getEyePosition());
                return d <= c.scanRadius * c.scanRadius;
            }
            return true;
        }
        double lim = c.scanRadius > 0 ? c.scanRadius : player.blockInteractionRange() + 1.0;
        return new AABB(pos).inflate(0.05).distanceToSqr(player.getEyePosition()) <= lim * lim;
    }

    private static int scanCubeRadius(LocalPlayer player) {
        OmniConfig c = OmniConfig.get();
        double lim = c.scanRadius > 0 ? c.scanRadius : player.blockInteractionRange() + 1.0;
        return (int) Math.ceil(Math.min(lim, 64.0)) + 1;
    }

    private List<BlockPos> findContainers(Minecraft mc) {
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        BlockPos origin = player.blockPosition();
        int r = scanCubeRadius(player);
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(origin.offset(-r, -r, -r), origin.offset(r, r, r))) {
            BlockPos pos = p.immutable();
            if (!(level.getBlockEntity(pos) instanceof Container container)) continue;
            if (container.getContainerSize() <= 0) continue;
            if (!withinScanRange(player, pos)) continue;
            BlockState state = level.getBlockState(pos);
            if (state.hasProperty(ChestBlock.TYPE) && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
                Direction dir = ChestBlock.getConnectedDirection(state);
                if (dir != null && pos.relative(dir).compareTo(pos) < 0) continue;
            }
            out.add(pos);
        }
        out.sort(Comparator.comparingDouble(p -> origin.distSqr(p)));
        return out;
    }

    private void detectCraftingTable(Minecraft mc) {
        craftingTablePos = null;
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        Vec3 eye = player.getEyePosition();
        double best = Double.MAX_VALUE;
        BlockPos origin = player.blockPosition();
        int r = scanCubeRadius(player);
        for (BlockPos p : BlockPos.betweenClosed(origin.offset(-r, -r, -r), origin.offset(r, r, r))) {
            BlockPos pos = p.immutable();
            if (!level.getBlockState(pos).is(Blocks.CRAFTING_TABLE)) continue;
            if (!withinScanRange(player, pos)) continue;
            double d = new AABB(pos).inflate(0.05).distanceToSqr(eye);
            if (d < best) {
                best = d;
                craftingTablePos = pos;
            }
        }
    }

    private void tickScan(Minecraft mc) {
        while (true) {
            if (session == null) {
                BlockPos next = pendingScan.poll();
                if (next == null) {
                    finishScan(mc);
                    return;
                }
                if (mc.player.isShiftKeyDown()) {
                    pendingScan.addFirst(next);
                    return;
                }
                session = new ContainerSession(next, sessionTimeoutMs());
                session.start(mc);
                return;
            }
            ContainerSession s = session;
            if (s.phase() == ContainerSession.Phase.SYNCED) {
                Snapshot snap = snapshotFromMenu(mc, s, s.menu());
                snapshots.put(s.pos(), snap);
                if (snap != null && shareChestTracker()) ChestTrackerBridge.writeMemory(mc, s.pos(), snap.slots());
                s.close(mc);
                session = null;
                scanProgress++;
                status = "扫描中 " + scanProgress + "/" + scanTotal;
                if ((scanProgress & 3) == 0) rebuildItems();
                continue;
            }
            if (s.phase() == ContainerSession.Phase.FAILED || s.phase() == ContainerSession.Phase.CLOSED) {
                s.abort(mc);
                session = null;
                scanProgress++;
                continue;
            }
            return;
        }
    }

    private void finishScan(Minecraft mc) {
        session = null;
        mode = Mode.IDLE;
        snapshots.keySet().retainAll(scanKeep); // 已不存在的容器在扫描结束后再移除
        status = "在线 " + snapshots.size() + " 个容器";
        rebuildItems();
        syncZone(mc);
        markRecipesDirty(mc);
        Runnable after = afterScanAction;
        afterScanAction = null;
        if (after != null) after.run();
    }

    private Snapshot snapshotFromMenu(Minecraft mc, ContainerSession s, AbstractContainerMenu menu) {
        if (menu == null) return null;
        String label = mc.level.getBlockState(s.pos()).getBlock().getName().getString();
        return new Snapshot(s.pos(), ContainerSession.copyContainerSlots(menu), label);
    }

    private void rebuildItems() {
        // 按 物品+组件(NBT) 聚合：不同附魔/自定义名称/潜影盒内容不会合并在一起
        List<ItemStack> icons = new ArrayList<>();
        List<long[]> totals = new ArrayList<>();
        Map<Integer, List<Integer>> buckets = new HashMap<>();
        for (Snapshot s : snapshots.values()) {
            Set<Integer> seen = new HashSet<>();
            for (ItemStack st : s.slots()) {
                if (st.isEmpty()) continue;
                int hash = ItemStack.hashItemAndComponents(st);
                List<Integer> bucket = buckets.computeIfAbsent(hash, k -> new ArrayList<>());
                int idx = -1;
                for (int cand : bucket) {
                    if (ItemStack.isSameItemSameComponents(icons.get(cand), st)) {
                        idx = cand;
                        break;
                    }
                }
                if (idx < 0) {
                    icons.add(st.copyWithCount(1));
                    totals.add(new long[2]);
                    idx = icons.size() - 1;
                    bucket.add(idx);
                }
                totals.get(idx)[0] += st.getCount();
                if (seen.add(idx)) totals.get(idx)[1]++;
            }
        }
        List<ItemEntry> list = new ArrayList<>();
        for (int i = 0; i < icons.size(); i++) {
            ItemStack icon = icons.get(i);
            list.add(new ItemEntry(icon, icon.getHoverName(), totals.get(i)[0], (int) totals.get(i)[1], searchTextFor(icon),
                    OmniConfig.get().favorites.contains(favKey(icon))));
        }
        list.sort(Comparator.comparing(ie -> ie.name().getString().toLowerCase(Locale.ROOT)));
        items.clear();
        items.addAll(list);
        invalidateCaches();
    }

    // ------------------------------------------------------------------ 拿取

    public void requestTake(Minecraft mc, ItemStack reference, int amount, boolean all) {
        if (reference == null || reference.isEmpty() || mc.player == null) return;
        if (mode != Mode.IDLE) {
            ItemStack copy = reference.copy();
            pendingRequests.add(() -> requestTake(mc, copy, amount, all));
            return;
        }
        beginTake(mc, reference.copy(), all ? Long.MAX_VALUE : amount, all);
        mode = Mode.TAKING;
        status = "拿取中...";
    }

    /** 只从指定的一个容器拿取（容器视图用）。 */
    public void requestTakeFrom(Minecraft mc, BlockPos only, ItemStack reference, int amount, boolean all) {
        if (reference == null || reference.isEmpty() || mc.player == null || only == null) return;
        if (mode != Mode.IDLE) {
            ItemStack copy = reference.copy();
            pendingRequests.add(() -> requestTakeFrom(mc, only, copy, amount, all));
            return;
        }
        beginTake(mc, reference.copy(), all ? Long.MAX_VALUE : amount, all);
        takeQueue.clear();
        takeQueue.add(only);
        mode = Mode.TAKING;
        status = "拿取中...";
    }

    private void beginTake(Minecraft mc, ItemStack reference, long amount, boolean all) {
        takeRef = reference.copyWithCount(1);
        takeRemaining = amount;
        takeAll = all;
        takeFull = false;
        takeMoved = 0;
        takeBefore = 0;
        settling = false;
        settleTicks = 0;
        clicks.clear();
        takeQueue.clear();
        for (Snapshot s : snapshots.values()) {
            for (ItemStack st : s.slots()) {
                if (!st.isEmpty() && ItemStack.isSameItemSameComponents(st, takeRef)) {
                    takeQueue.add(s.pos());
                    break;
                }
            }
        }
        takeJobActive = true;
    }

    private void tickTake(Minecraft mc) {
        if (takeStep(mc)) {
            takeJobActive = false;
            mode = Mode.IDLE;
            if (takeMoved > 0) {
                status = "已拿取 " + takeMoved + " 个";
                pickUpPending(mc);
            } else {
                pendingPickupRef = ItemStack.EMPTY;
                status = takeFull ? "背包已满或无法拿取" : "没有可拿取的物品";
                if (queueRetry != null) {
                    ZoneStore.Zone rz = queueRetryZone != null ? queueRetryZone : activeZone;
                    queueRetry.addRetry();
                    String nm = queueRetry.ref().getHoverName().getString();
                    if (rz != null && queueRetry.retries() <= 3) {
                        rz.queue.add(queueRetry); // 放回队尾，不卡住后面的队列项
                        status += " · 队列「" + nm + "」稍后重试(" + queueRetry.retries() + "/3)";
                    } else {
                        status = "队列项已取消：" + nm + "（背包满或物品不存在）";
                    }
                    ZoneStore.requestSave(mc);
                }
            }
            queueRetry = null;
            queueRetryZone = null;
            rebuildItems();
            markRecipesDirty(mc);
        }
    }

    /** 驱动拿取子任务，完成时返回 true。 */
    private boolean takeStep(Minecraft mc) {
        while (true) {
            if (session == null) {
                if (takeRemaining <= 0 || takeFull) return true;
                BlockPos next;
                while ((next = takeQueue.poll()) != null && !snapshotHasItem(next, takeRef)) {
                    // 快照里已经没有这个物品了，跳过
                }
                if (next == null) return true;
                if (mc.player.isShiftKeyDown()) {
                    takeQueue.addFirst(next);
                    return false;
                }
                session = new ContainerSession(next, sessionTimeoutMs());
                session.start(mc);
                clicks.clear();
                settling = false;
                settleTicks = 0;
                takeBefore = 0;
                return false;
            }
            ContainerSession s = session;
            if (s.phase() == ContainerSession.Phase.SYNCED) {
                if (settling) {
                    if (lastContainerPacketAt > settleStartAt || --settleTicks <= 0) {
                        finishTakeContainer(mc, s);
                        continue;
                    }
                    return false;
                }
                if (clicks.isEmpty()) {
                    planTakeClicks(s);
                    if (clicks.isEmpty()) {
                        finishTakeContainer(mc, s);
                        continue;
                    }
                }
                int budget = CLICKS_PER_TICK;
                while (budget-- > 0 && !clicks.isEmpty()) {
                    Click c = clicks.poll();
                    mc.gameMode.handleContainerInput(s.menu().containerId, c.slot(), c.button(), c.input(), mc.player);
                }
                if (clicks.isEmpty()) {
                    settling = true;
                    settleTicks = OmniConfig.get().settleTicks;
                    settleStartAt = System.currentTimeMillis();
                }
                return false;
            }
            if (s.phase() == ContainerSession.Phase.FAILED || s.phase() == ContainerSession.Phase.CLOSED) {
                s.abort(mc);
                session = null;
                settling = false;
                continue;
            }
            return false;
        }
    }

    private void planTakeClicks(ContainerSession s) {
        AbstractContainerMenu menu = s.menu();
        if (menu == null) return;
        int containerSlots = ContainerSession.containerSlots(menu);
        takeBefore = countInSlots(menu, containerSlots, takeRef);
        long need = takeRemaining;
        for (int i = 0; i < containerSlots && need > 0; i++) {
            ItemStack st = menu.slots.get(i).getItem();
            if (st.isEmpty() || !ItemStack.isSameItemSameComponents(st, takeRef)) continue;
            int count = st.getCount();
            if (need >= count) {
                clicks.add(new Click(i, 0, ContainerInput.QUICK_MOVE));
                need -= count;
            } else {
                int k = (int) Math.min(need, count - 1);
                int target = findPlayerSlot(menu, containerSlots, st);
                if (target < 0) {
                    takeFull = true;
                    break;
                }
                clicks.add(new Click(i, 0, ContainerInput.PICKUP));
                for (int n = 0; n < k; n++) clicks.add(new Click(target, 1, ContainerInput.PICKUP));
                clicks.add(new Click(i, 0, ContainerInput.PICKUP));
                need -= k;
            }
        }
    }

    private int findPlayerSlot(AbstractContainerMenu menu, int containerSlots, ItemStack reference) {
        for (int j = containerSlots; j < menu.slots.size(); j++) {
            ItemStack p = menu.slots.get(j).getItem();
            if (!p.isEmpty() && ItemStack.isSameItemSameComponents(p, reference) && p.getCount() < p.getMaxStackSize()) {
                return j;
            }
        }
        for (int j = containerSlots; j < menu.slots.size(); j++) {
            if (menu.slots.get(j).getItem().isEmpty()) return j;
        }
        return -1;
    }

    private void finishTakeContainer(Minecraft mc, ContainerSession s) {
        AbstractContainerMenu menu = s.menu();
        if (menu != null) {
            int containerSlots = ContainerSession.containerSlots(menu);
            long after = countInSlots(menu, containerSlots, takeRef);
            long moved = Math.max(0, takeBefore - after);
            takeMoved += moved;
            takeRemaining = Math.max(0, takeRemaining - moved);
            if (moved <= 0 && takeBefore > 0) takeFull = true;
            if (moved > 0) {
                recordOrigin(takeRef, s.pos());
                addLog("取出", takeRef, moved, s.pos());
            }
            Snapshot snap = snapshotFromMenu(mc, s, menu);
            if (snap != null) {
                snapshots.put(s.pos(), snap);
                if (shareChestTracker()) ChestTrackerBridge.writeMemory(mc, s.pos(), snap.slots());
            }
        }
        s.close(mc);
        session = null;
        settling = false;
        settleTicks = 0;
        clicks.clear();
        syncZone(mc);
        rebuildItems();
    }

    private static long countInSlots(AbstractContainerMenu menu, int slots, ItemStack ref) {
        long n = 0;
        for (int i = 0; i < slots && i < menu.slots.size(); i++) {
            ItemStack st = menu.slots.get(i).getItem();
            if (!st.isEmpty() && ItemStack.isSameItemSameComponents(st, ref)) n += st.getCount();
        }
        return n;
    }

    private long countInPlayerComponents(Minecraft mc, ItemStack ref) {
        long n = 0;
        for (ItemStack st : mc.player.getInventory().getNonEquipmentItems()) {
            if (!st.isEmpty() && ItemStack.isSameItemSameComponents(st, ref)) n += st.getCount();
        }
        return n;
    }

    private long countInPlayer(Minecraft mc, Item item) {
        long n = 0;
        for (ItemStack st : mc.player.getInventory().getNonEquipmentItems()) {
            if (!st.isEmpty() && st.getItem() == item) n += st.getCount();
        }
        return n;
    }

    // ------------------------------------------------------------------ 合成

    private void rebuildRecipes(Minecraft mc) {
        List<RecipeEntry> list = new ArrayList<>();
        recipes = list;
        recipeGroups = new ArrayList<>();
        if (mc.player == null || mc.level == null || !quickShulker || craftingTablePos == null) return;
        ContextMap ctx = SlotDisplayContext.fromLevel(mc.level);
        Map<Item, Long> available = availableItems(mc);
        Map<Item, List<RecipeEntry>> byResult = new LinkedHashMap<>();
        Map<Item, ItemStack> results = new HashMap<>();
        for (RecipeCollection col : mc.player.getRecipeBook().getCollections()) {
            for (RecipeDisplayEntry e : col.getRecipes()) {
                if (!(e.display() instanceof ShapedCraftingRecipeDisplay)
                        && !(e.display() instanceof ShapelessCraftingRecipeDisplay)) {
                    continue;
                }
                Optional<List<Ingredient>> reqs = e.craftingRequirements();
                if (reqs.isEmpty() || reqs.get().isEmpty()) continue;
                ItemStack result = e.display().result().resolveForFirstStack(ctx);
                if (result.isEmpty()) continue;
                RecipeEntry entry = new RecipeEntry(e.id(), result.copy(), reqs.get(),
                        planIngredients(reqs.get(), available) != null);
                list.add(entry);
                byResult.computeIfAbsent(result.getItem(), k -> new ArrayList<>()).add(entry);
                results.putIfAbsent(result.getItem(), result.copy());
            }
        }
        list.sort(Comparator.comparing(r -> r.result().getHoverName().getString().toLowerCase(Locale.ROOT)));
        List<RecipeGroup> groups = new ArrayList<>();
        for (Map.Entry<Item, List<RecipeEntry>> en : byResult.entrySet()) {
            groups.add(new RecipeGroup(results.get(en.getKey()), en.getValue(),
                    OmniConfig.get().favoriteRecipes.contains(BuiltInRegistries.ITEM.getKey(en.getKey()).toString())));
        }
        groups.sort(Comparator.comparing(g -> g.result().getHoverName().getString().toLowerCase(Locale.ROOT)));
        recipeGroups = groups;
    }

    public Map<Item, Long> availableItems(Minecraft mc) {
        Map<Item, Long> map = new HashMap<>();
        for (Snapshot s : snapshots.values()) {
            for (ItemStack st : s.slots()) {
                if (!st.isEmpty()) map.merge(st.getItem(), (long) st.getCount(), Long::sum);
            }
        }
        for (ItemStack st : mc.player.getInventory().getNonEquipmentItems()) {
            if (!st.isEmpty()) map.merge(st.getItem(), (long) st.getCount(), Long::sum);
        }
        return map;
    }

    private static Map<Item, Integer> planIngredients(List<Ingredient> reqs, Map<Item, Long> available) {
        Map<Item, Long> left = new HashMap<>(available);
        Map<Item, Integer> plan = new LinkedHashMap<>();
        for (Ingredient ing : reqs) {
            boolean found = false;
            for (Holder<Item> h : CraftPrefs.ordered(ing.items().toList())) {
                Item it = h.value();
                long c = left.getOrDefault(it, 0L);
                if (c > 0) {
                    left.put(it, c - 1);
                    plan.merge(it, 1, Integer::sum);
                    found = true;
                    break;
                }
            }
            if (!found) return null;
        }
        return plan;
    }

    /** 用现有库存（附近容器 + 背包）最多能合成多少次（显示用，上限 9999；按材料组可用总量估算）。 */
    public int maxCraftable(Minecraft mc, RecipeEntry entry) {
        if (mc.player == null) return 0;
        Map<Item, Long> available = availableItems(mc);
        List<List<Holder<Item>>> groups = new ArrayList<>();
        List<Integer> needs = new ArrayList<>();
        for (Ingredient ing : entry.requirements()) {
            List<Holder<Item>> ord = CraftPrefs.ordered(ing.items().toList());
            int found = -1;
            for (int i = 0; i < groups.size(); i++) {
                if (sameItems(groups.get(i), ord)) {
                    found = i;
                    break;
                }
            }
            if (found >= 0) needs.set(found, needs.get(found) + 1);
            else {
                groups.add(ord);
                needs.add(1);
            }
        }
        long best = Long.MAX_VALUE;
        for (int i = 0; i < groups.size(); i++) {
            long sum = 0;
            for (Holder<Item> h : groups.get(i)) sum += available.getOrDefault(h.value(), 0L);
            best = Math.min(best, sum / Math.max(1, needs.get(i)));
        }
        if (best == Long.MAX_VALUE) return 0;
        return (int) Math.min(9999L, best);
    }

    private static boolean sameItems(List<Holder<Item>> a, List<Holder<Item>> b) {
        if (a.size() != b.size()) return false;
        for (Holder<Item> x : a) {
            boolean ok = false;
            for (Holder<Item> y : b) {
                if (x.value() == y.value()) {
                    ok = true;
                    break;
                }
            }
            if (!ok) return false;
        }
        return true;
    }

    /** 精确计算最多能合成多少次（贪心规划，上限 cap）。 */
    private static int maxCraftsExact(List<Ingredient> reqs, Map<Item, Long> available, int cap) {
        long total = 0;
        for (long v : available.values()) total += v;
        int hi = (int) Math.min(cap, total / Math.max(1, reqs.size()));
        int lo = 0;
        while (lo < hi) {
            int mid = (lo + hi + 1) / 2;
            if (planIngredients(repeat(reqs, mid), available) != null) lo = mid;
            else hi = mid - 1;
        }
        return lo;
    }

    private static List<Ingredient> repeat(List<Ingredient> reqs, int times) {
        List<Ingredient> out = new ArrayList<>(reqs.size() * times);
        for (int i = 0; i < times; i++) out.addAll(reqs);
        return out;
    }

    /** 合成全部：最多按 64 次一批处理；合成一次：1 次。 */
    public void requestCraft(Minecraft mc, RecipeEntry entry, boolean max) {
        if (entry == null || mc.player == null) return;
        if (mode != Mode.IDLE) {
            pendingRequests.add(() -> requestCraft(mc, entry, max));
            return;
        }
        if (!readyToCraft(mc)) return;
        int crafts = 1;
        if (max) {
            crafts = Math.min(64, maxCraftsExact(entry.requirements(), availableItems(mc), 1024));
        }
        beginCraft(mc, entry, crafts);
    }

    /** 按指定数量合成：byItems=true 时 amount 是成品个数（向上取整为次数），否则是合成次数。 */
    public void requestCraftAmount(Minecraft mc, RecipeEntry entry, int amount, boolean byItems) {
        if (entry == null || mc.player == null) return;
        if (mode != Mode.IDLE) {
            pendingRequests.add(() -> requestCraftAmount(mc, entry, amount, byItems));
            return;
        }
        if (!readyToCraft(mc)) return;
        int perCraft = Math.max(1, entry.result().getCount());
        int crafts = byItems ? (amount + perCraft - 1) / perCraft : amount;
        crafts = Math.max(1, crafts);
        int max = maxCraftsExact(entry.requirements(), availableItems(mc), 1024);
        crafts = Math.min(crafts, Math.min(1024, max));
        beginCraft(mc, entry, crafts);
    }

    private boolean readyToCraft(Minecraft mc) {
        if (!quickShulker || craftingTablePos == null) {
            status = "需要快捷潜影盒与附近的工作台";
            return false;
        }
        return true;
    }

    private void beginCraft(Minecraft mc, RecipeEntry entry, int crafts) {
        if (crafts <= 0) {
            status = "材料不足";
            return;
        }
        Map<Item, Long> available = availableItems(mc);
        Map<Item, Integer> plan = planIngredients(repeat(entry.requirements(), crafts), available);
        if (plan == null) {
            status = "材料不足";
            return;
        }
        craftPlan = new ArrayDeque<>(plan.entrySet());
        craftOutputRef = entry.result().copy();
        craftedBefore = countInPlayerComponents(mc, craftOutputRef);
        craftRecipeId = entry.id();
        craftUseMax = true;
        craftTarget = crafts;
        craftTaken = 0;
        craftStep = 0;
        craftIterations = 0;
        craftSettle = 0;
        takeJobActive = false;
        craftCollectStarted = false;
        craftReplaced = false;
        craftCollectQueue.clear();
        craftCollectNeed.clear();
        craftCollectTotals.clear();
        mode = Mode.CRAFTING;
        status = "合成中 " + crafts + " 次...";
    }

    private void tickCraft(Minecraft mc) {
        switch (craftStep) {
            case 0 -> tickCraftCollect(mc);
            case 1 -> tickCraftOpenTable(mc);
            case 2 -> tickCraftWaitResult(mc);
            case 3 -> tickCraftTakeResult(mc);
            default -> finishCraft(mc, null);
        }
    }

    private void tickCraftCollect(Minecraft mc) {
        if (craftPlan == null || craftPlan.isEmpty()) {
            craftStep = 1;
            return;
        }
        if (!craftCollectStarted) {
            craftCollectStarted = true;
            craftCollectTotals.clear();
            craftCollectNeed.clear();
            craftCollectQueue.clear();
            for (Map.Entry<Item, Integer> e : craftPlan) {
                craftCollectTotals.put(e.getKey(), e.getValue());
            }
            recomputeCraftNeed(mc);
            if (!craftCollectNeed.isEmpty()) {
                for (Snapshot s : snapshots.values()) {
                    for (ItemStack st : s.slots()) {
                        if (!st.isEmpty() && craftCollectNeed.containsKey(st.getItem())) {
                            craftCollectQueue.add(s.pos());
                            break;
                        }
                    }
                }
            }
        }
        if (craftCollectNeed.isEmpty()) {
            craftStep = 1;
            return;
        }
        while (true) {
            if (session == null) {
                BlockPos next = craftCollectQueue.poll();
                while (next != null && !snapshotHasNeeded(next)) {
                    next = craftCollectQueue.poll(); // 需要的材料已经拿够了，跳过这些容器，不再多翻
                }
                if (next == null) {
                    if (!craftCollectNeed.isEmpty()) {
                        finishCraft(mc, "材料不足，未进行合成（已取出的材料留在背包）");
                    } else {
                        craftStep = 1;
                    }
                    return;
                }
                if (mc.player.isShiftKeyDown()) {
                    craftCollectQueue.addFirst(next);
                    return;
                }
                session = new ContainerSession(next, sessionTimeoutMs());
                session.start(mc);
                clicks.clear();
                settling = false;
                settleTicks = 0;
                return;
            }
            ContainerSession s = session;
            if (s.phase() == ContainerSession.Phase.SYNCED) {
                if (settling) {
                    if (lastContainerPacketAt > settleStartAt || --settleTicks <= 0) {
                        finishCraftCollectContainer(mc, s);
                        continue;
                    }
                    return;
                }
                if (clicks.isEmpty()) {
                    planCraftCollectClicks(s);
                    if (clicks.isEmpty()) {
                        finishCraftCollectContainer(mc, s);
                        continue;
                    }
                }
                int budget = CLICKS_PER_TICK;
                while (budget-- > 0 && !clicks.isEmpty()) {
                    Click c = clicks.poll();
                    mc.gameMode.handleContainerInput(s.menu().containerId, c.slot(), c.button(), c.input(), mc.player);
                }
                if (clicks.isEmpty()) {
                    settling = true;
                    settleTicks = OmniConfig.get().settleTicks;
                    settleStartAt = System.currentTimeMillis();
                }
                return;
            }
            if (s.phase() == ContainerSession.Phase.FAILED || s.phase() == ContainerSession.Phase.CLOSED) {
                s.abort(mc);
                session = null;
                settling = false;
                continue;
            }
            return;
        }
    }

    /** 同一个容器一趟把这次合成需要的所有材料都取出来，避免每个材料各开一次同一个箱子。 */
    private void planCraftCollectClicks(ContainerSession s) {
        AbstractContainerMenu menu = s.menu();
        if (menu == null) return;
        int containerSlots = ContainerSession.containerSlots(menu);
        Map<Item, Integer> needNow = new LinkedHashMap<>(craftCollectNeed);
        for (int i = 0; i < containerSlots; i++) {
            ItemStack st = menu.slots.get(i).getItem();
            if (st.isEmpty()) continue;
            Integer need = needNow.get(st.getItem());
            if (need == null || need <= 0) continue;
            int count = st.getCount();
            if (need >= count) {
                clicks.add(new Click(i, 0, ContainerInput.QUICK_MOVE));
                needNow.put(st.getItem(), need - count);
            } else {
                int k = Math.min(need, count - 1);
                int target = findPlayerSlot(menu, containerSlots, st);
                if (target < 0) continue;
                clicks.add(new Click(i, 0, ContainerInput.PICKUP));
                for (int n = 0; n < k; n++) clicks.add(new Click(target, 1, ContainerInput.PICKUP));
                clicks.add(new Click(i, 0, ContainerInput.PICKUP));
                needNow.put(st.getItem(), need - k);
            }
        }
    }

    private void finishCraftCollectContainer(Minecraft mc, ContainerSession s) {
        AbstractContainerMenu menu = s.menu();
        if (menu != null) {
            Snapshot snap = snapshotFromMenu(mc, s, menu);
            if (snap != null) {
                snapshots.put(s.pos(), snap);
                if (shareChestTracker()) ChestTrackerBridge.writeMemory(mc, s.pos(), snap.slots());
            }
        }
        s.close(mc);
        session = null;
        settling = false;
        settleTicks = 0;
        clicks.clear();
        syncZone(mc);
        recomputeCraftNeed(mc);
        rebuildItems();
    }

    private void recomputeCraftNeed(Minecraft mc) {
        craftCollectNeed.clear();
        for (Map.Entry<Item, Integer> e : craftCollectTotals.entrySet()) {
            long have = countInPlayer(mc, e.getKey());
            int need = e.getValue() - (int) Math.min(Integer.MAX_VALUE, have);
            if (need > 0) craftCollectNeed.put(e.getKey(), need);
        }
    }

    private void tickCraftOpenTable(Minecraft mc) {
        if (session == null) {
            if (mc.player.isShiftKeyDown()) return;
            detectCraftingTable(mc);
            BlockPos table = craftingTablePos;
            if (table == null) {
                finishCraft(mc, "附近没有工作台");
                return;
            }
            session = new ContainerSession(table, sessionTimeoutMs());
            session.start(mc);
            return;
        }
        ContainerSession s = session;
        if (s.phase() == ContainerSession.Phase.SYNCED) {
            mc.gameMode.handlePlaceRecipe(s.menu().containerId, craftRecipeId, craftUseMax);
            craftIterations = 0;
            craftEmptyTicks = 0;
            craftDeadline = System.currentTimeMillis() + 1500L;
            craftStep = 2;
        } else if (s.phase() == ContainerSession.Phase.FAILED || s.phase() == ContainerSession.Phase.CLOSED) {
            s.abort(mc);
            session = null;
            finishCraft(mc, "无法打开工作台");
        }
    }

    /** 等待服务端把材料放进合成格并算出第一个结果（不依赖固定 tick 数，高延迟也不丢）。 */
    private void tickCraftWaitResult(Minecraft mc) {
        ContainerSession s = session;
        if (s == null || s.phase() != ContainerSession.Phase.SYNCED || s.menu() == null) {
            finishCraft(mc, "工作台已关闭");
            return;
        }
        ItemStack result = s.menu().slots.get(0).getItem();
        if (!result.isEmpty()) {
            takeCraftResult(mc, s);
            return;
        }
        if (System.currentTimeMillis() > craftDeadline) {
            finishCraft(mc, null);
        }
    }

    /** 取走结果槽并继续：直到达到目标次数；合成格空了但次数未到则再放一次配方。 */
    private void tickCraftTakeResult(Minecraft mc) {
        ContainerSession s = session;
        if (s == null || s.phase() != ContainerSession.Phase.SYNCED || s.menu() == null) {
            finishCraft(mc, "工作台已关闭");
            return;
        }
        ItemStack result = s.menu().slots.get(0).getItem();
        if (!result.isEmpty()) {
            if (craftTaken >= craftTarget) {
                s.close(mc);
                session = null;
                finishCraft(mc, null);
                return;
            }
            takeCraftResult(mc, s);
            return;
        }
        // 结果槽为空：若合成格也已经空了，说明这一批做完了
        boolean gridEmpty = true;
        for (int i = 1; i <= 9 && i < s.menu().slots.size(); i++) {
            if (!s.menu().slots.get(i).getItem().isEmpty()) {
                gridEmpty = false;
                break;
            }
        }
        craftEmptyTicks++;
        if (gridEmpty || craftEmptyTicks >= 15 || System.currentTimeMillis() > craftDeadline) {
            if (craftTaken < craftTarget && !craftReplaced) {
                // 次数还没到：让服务端用背包里剩下的材料再试放一批（只重试一次，避免卡住循环等超时）
                craftReplaced = true;
                mc.gameMode.handlePlaceRecipe(s.menu().containerId, craftRecipeId, true);
                craftEmptyTicks = 0;
                craftDeadline = System.currentTimeMillis() + 1500L;
                craftStep = 2;
                return;
            }
            s.close(mc);
            session = null;
            finishCraft(mc, null);
        }
    }

    private void takeCraftResult(Minecraft mc, ContainerSession s) {
        mc.gameMode.handleContainerInput(s.menu().containerId, 0, 0, ContainerInput.QUICK_MOVE, mc.player);
        craftIterations++;
        craftTaken++;
        craftEmptyTicks = 0;
        craftReplaced = false;
        craftDeadline = System.currentTimeMillis() + 1500L;
        craftStep = 3;
    }

    private void finishCraft(Minecraft mc, String message) {
        if (session != null) {
            session.close(mc);
            session = null;
        }
        craftPlan = null;
        craftCollectStarted = false;
        craftReplaced = false;
        craftCollectQueue.clear();
        craftCollectNeed.clear();
        craftCollectTotals.clear();
        takeJobActive = false;
        mode = Mode.IDLE;
        rebuildItems();
        long crafted = craftOutputRef.isEmpty() ? 0 : countInPlayerComponents(mc, craftOutputRef) - craftedBefore;
        if (message == null && crafted > 0 && OmniConfig.get().craftOutputToContainer) {
            beginDeposit(mc, -1, craftOutputRef.copy(), crafted, true);
            if (depositQueue.isEmpty()) {
                status = "合成完成（" + craftTaken + " 次），但没有可存入的容器空间";
            } else {
                mode = Mode.DEPOSITING;
                status = "合成完成，存入容器中...";
            }
        } else {
            status = message != null ? message : (craftTaken > 0 ? "合成完成（" + craftTaken + " 次）" : "合成未完成（材料或工作台不可用）");
        }
        if (craftTaken > 0 && !craftOutputRef.isEmpty()) {
            addLog("合成", craftOutputRef, crafted, null);
        }
        markRecipesDirty(mc);
    }

    /** 附近容器的剩余空间：{空格子数, 还能放入的物品总数}。 */
    public long[] containerFreeSpace() {
        long emptySlots = 0;
        long capacity = 0;
        for (Snapshot s : snapshots.values()) {
            for (ItemStack st : s.slots()) {
                if (st.isEmpty()) {
                    emptySlots++;
                    capacity += 64;
                } else {
                    capacity += Math.max(0, st.getMaxStackSize() - st.getCount());
                }
            }
        }
        return new long[]{emptySlots, capacity};
    }

    // ------------------------------------------------------------------ 存入（背包 → 附近容器）

    /** 把玩家背包某个槽位（或全部同类物品）存入附近容器。invIndex 为背包索引 0-35。 */
    public void requestDeposit(Minecraft mc, int invIndex, ItemStack reference, int amount, boolean all) {
        if (reference == null || reference.isEmpty() || mc.player == null) return;
        if (mode != Mode.IDLE) {
            ItemStack refCopy = reference.copy();
            pendingRequests.add(() -> requestDeposit(mc, invIndex, refCopy, amount, all));
            return;
        }
        if (snapshots.isEmpty()) {
            status = "没有可存入的容器";
            return;
        }
        beginDeposit(mc, invIndex, reference.copy(), all ? Long.MAX_VALUE : amount, all);
        mode = Mode.DEPOSITING;
        status = "存入中...";
    }

    private void beginDeposit(Minecraft mc, int invIndex, ItemStack ref, long amount, boolean all) {
        lastDepositEntries.clear();
        depositRef = ref;
        depositRemaining = amount;
        depositAll = all;
        depositInvIndex = invIndex;
        depositMoved = 0;
        depositBefore = 0;
        settling = false;
        settleTicks = 0;
        clicks.clear();
        depositQueue.clear();
        BlockPos origin = originOf(ref);
        BlockPos originPos = null;
        List<BlockPos> stackable = new ArrayList<>();
        List<BlockPos> others = new ArrayList<>();
        for (Snapshot s : snapshots.values()) {
            boolean canStack = false;
            boolean space = false;
            for (ItemStack st : s.slots()) {
                if (st.isEmpty()) {
                    space = true;
                } else if (ItemStack.isSameItemSameComponents(st, ref)) {
                    if (st.getCount() < st.getMaxStackSize()) {
                        canStack = true;
                        space = true;
                    }
                }
            }
            if (!space) continue; // 快照显示该容器已满或无法堆叠同种物品，跳过
            if (s.pos().equals(origin)) {
                originPos = s.pos();        // 第一优先：放回原来拿出来的容器
            } else if (canStack) {
                stackable.add(s.pos());     // 第二优先：已有同类且还能堆叠的容器
            } else {
                others.add(s.pos());        // 其余有空间的容器
            }
        }
        if (originPos != null) depositQueue.add(originPos);
        depositQueue.addAll(stackable);
        depositQueue.addAll(others);
        depositJobActive = true;
    }

    private void tickDeposit(Minecraft mc) {
        if (depositStep(mc)) {
            depositJobActive = false;
            mode = Mode.IDLE;
            status = depositMoved > 0 ? "已存入 " + depositMoved + " 个" : "没有空间或无法存入";
            rebuildItems();
            markRecipesDirty(mc);
        }
    }

    /** 驱动存入子任务，完成时返回 true。 */
    private boolean depositStep(Minecraft mc) {
        while (true) {
            if (session == null) {
                if (depositRemaining <= 0) return true;
                BlockPos next;
                while ((next = depositQueue.poll()) != null && !snapshotHasSpace(next, depositRef)) {
                    // 快照里已经没有空间了，跳过
                }
                if (next == null) return true;
                if (mc.player.isShiftKeyDown()) {
                    depositQueue.addFirst(next);
                    return false;
                }
                session = new ContainerSession(next, sessionTimeoutMs());
                session.start(mc);
                clicks.clear();
                settling = false;
                settleTicks = 0;
                depositBefore = 0;
                return false;
            }
            ContainerSession s = session;
            if (s.phase() == ContainerSession.Phase.SYNCED) {
                if (settling) {
                    if (lastContainerPacketAt > settleStartAt || --settleTicks <= 0) {
                        finishDepositContainer(mc, s);
                        continue;
                    }
                    return false;
                }
                if (clicks.isEmpty()) {
                    planDepositClicks(s);
                    if (clicks.isEmpty()) {
                        finishDepositContainer(mc, s);
                        continue;
                    }
                }
                int budget = CLICKS_PER_TICK;
                while (budget-- > 0 && !clicks.isEmpty()) {
                    Click c = clicks.poll();
                    mc.gameMode.handleContainerInput(s.menu().containerId, c.slot(), c.button(), c.input(), mc.player);
                }
                if (clicks.isEmpty()) {
                    settling = true;
                    settleTicks = OmniConfig.get().settleTicks;
                    settleStartAt = System.currentTimeMillis();
                }
                return false;
            }
            if (s.phase() == ContainerSession.Phase.FAILED || s.phase() == ContainerSession.Phase.CLOSED) {
                s.abort(mc);
                session = null;
                settling = false;
                continue;
            }
            return false;
        }
    }

    private static int menuSlotForInventoryIndex(int containerSlots, int invIndex) {
        if (invIndex < 0) return -1;
        return invIndex < 9 ? containerSlots + 27 + invIndex : containerSlots + (invIndex - 9);
    }

    private void planDepositClicks(ContainerSession s) {
        AbstractContainerMenu menu = s.menu();
        if (menu == null) return;
        int containerSlots = ContainerSession.containerSlots(menu);
        depositBefore = countMatchingInSlots(menu, containerSlots, depositRef);
        long need = depositRemaining;
        if (depositAll) {
            for (int j = containerSlots; j < menu.slots.size() && need > 0; j++) {
                ItemStack st = menu.slots.get(j).getItem();
                if (st.isEmpty() || !ItemStack.isSameItemSameComponents(st, depositRef)) continue;
                if (need >= st.getCount()) {
                    clicks.add(new Click(j, 0, ContainerInput.QUICK_MOVE));
                    need -= st.getCount();
                } else {
                    addPartialDepositClicks(menu, containerSlots, j, st, (int) need);
                    need = 0;
                }
            }
            return;
        }
        int j = menuSlotForInventoryIndex(containerSlots, depositInvIndex);
        if (j < 0 || j >= menu.slots.size()) return;
        ItemStack st = menu.slots.get(j).getItem();
        if (st.isEmpty() || !ItemStack.isSameItemSameComponents(st, depositRef)) return;
        if (need >= st.getCount()) {
            clicks.add(new Click(j, 0, ContainerInput.QUICK_MOVE));
        } else {
            addPartialDepositClicks(menu, containerSlots, j, st, (int) Math.min(need, st.getCount()));
        }
    }

    /** 从玩家槽位拾起整组，逐个右键放进容器（先补同类未满堆，再放空槽），最后把剩余放回玩家槽位。 */
    private void addPartialDepositClicks(AbstractContainerMenu menu, int containerSlots, int playerSlot, ItemStack stack, int k) {
        List<int[]> targets = new ArrayList<>();
        for (int i = 0; i < containerSlots; i++) {
            ItemStack c = menu.slots.get(i).getItem();
            if (!c.isEmpty() && ItemStack.isSameItemSameComponents(c, stack) && c.getCount() < c.getMaxStackSize()) {
                targets.add(new int[]{i, c.getMaxStackSize() - c.getCount()});
            }
        }
        for (int i = 0; i < containerSlots; i++) {
            if (menu.slots.get(i).getItem().isEmpty()) {
                targets.add(new int[]{i, Math.min(stack.getMaxStackSize(), k)});
            }
        }
        if (targets.isEmpty()) return;
        int left = k;
        clicks.add(new Click(playerSlot, 0, ContainerInput.PICKUP));
        for (int[] t : targets) {
            if (left <= 0) break;
            int n = Math.min(left, t[1]);
            for (int x = 0; x < n; x++) clicks.add(new Click(t[0], 1, ContainerInput.PICKUP));
            left -= n;
        }
        clicks.add(new Click(playerSlot, 0, ContainerInput.PICKUP));
    }

    private void finishDepositContainer(Minecraft mc, ContainerSession s) {
        AbstractContainerMenu menu = s.menu();
        if (menu != null) {
            int containerSlots = ContainerSession.containerSlots(menu);
            long after = countMatchingInSlots(menu, containerSlots, depositRef);
            long moved = Math.max(0, after - depositBefore);
            depositMoved += moved;
            depositRemaining = Math.max(0, depositRemaining - moved);
            if (moved > 0) {
                lastDepositEntries.add(new LogEntry(System.currentTimeMillis(), "存入", depositRef.copyWithCount(1), moved, s.pos()));
                addLog("存入", depositRef, moved, s.pos());
            }
            Snapshot snap = snapshotFromMenu(mc, s, menu);
            if (snap != null) {
                snapshots.put(s.pos(), snap);
                if (shareChestTracker()) ChestTrackerBridge.writeMemory(mc, s.pos(), snap.slots());
            }
        }
        s.close(mc);
        session = null;
        settling = false;
        settleTicks = 0;
        clicks.clear();
        syncZone(mc);
        rebuildItems();
    }

    private static long countMatchingInSlots(AbstractContainerMenu menu, int slots, ItemStack ref) {
        long n = 0;
        for (int i = 0; i < slots && i < menu.slots.size(); i++) {
            ItemStack st = menu.slots.get(i).getItem();
            if (!st.isEmpty() && ItemStack.isSameItemSameComponents(st, ref)) n += st.getCount();
        }
        return n;
    }

    private void recordOrigin(ItemStack ref, BlockPos pos) {
        if (ref == null || ref.isEmpty()) return;
        origins.removeIf(o -> ItemStack.isSameItemSameComponents(o.ref(), ref));
        origins.add(0, new Origin(ref.copyWithCount(1), pos));
        while (origins.size() > 512) origins.remove(origins.size() - 1);
    }

    private BlockPos originOf(ItemStack ref) {
        for (Origin o : origins) {
            if (ItemStack.isSameItemSameComponents(o.ref(), ref)) return o.pos();
        }
        return null;
    }

    // ------------------------------------------------------------------ 分区

    public ZoneStore.Zone activeZone() {
        return activeZone;
    }

    /** 玩家进入/离开分区锚点范围时切换工作缓存（每个分区的容器快照各自保存）。 */
    public void updateActiveZone(Minecraft mc) {
        if (mode != Mode.IDLE) return; // 任务进行中不切换分区，等空闲后再切
        ZoneStore.Zone z = ZoneStore.activeAt(mc);
        if (z == activeZone) return;
        if (activeZone != null) {
            activeZone.snapshots.clear();
            activeZone.snapshots.putAll(snapshots);
            ZoneStore.save(mc);
        }
        activeZone = z;
        selectedContainer = null;
        lastAutoScanAt = System.currentTimeMillis();
        snapshots.clear();
        items.clear();
        recipes = new ArrayList<>();
        recipeGroups = new ArrayList<>();
        afterScanAction = null;
        if (z != null) snapshots.putAll(z.snapshots);
        rebuildItems();
        if (z != null) {
            detectCraftingTable(mc);
            markRecipesDirty(mc);
            if (locateZoneId != null && locateZoneId.equals(z.id) && !locateItem.isEmpty()) {
                BlockPos found = findContainerWith(locateItem);
                if (found != null) {
                    selectedContainer = found;
                    status = "已定位 " + locateItem.getHoverName().getString() + " → 容器 ("
                            + found.getX() + "," + found.getY() + "," + found.getZ() + ")";
                }
                locateZoneId = null;
                locateItem = ItemStack.EMPTY;
            } else if (mode == Mode.IDLE) {
                status = "分区: " + z.name + (z.queue.isEmpty() ? "" : " · 队列 " + z.queue.size());
            }
        } else if (mode == Mode.IDLE) {
            status = "未在分区内（当前位置容器，可正常扫描/拿取）";
        }
    }

    private void syncZone(Minecraft mc) {
        if (activeZone == null) return;
        activeZone.snapshots.clear();
        activeZone.snapshots.putAll(snapshots);
        activeZone.lastScan = System.currentTimeMillis();
        ZoneStore.requestSave(mc);
    }

    /** 把"从别的分区取物"加入队列：等玩家到达那个分区的入口后自动扫描并取出。 */
    public void queueTake(Minecraft mc, ZoneStore.Zone zone, ItemStack ref, int amount, boolean all) {
        if (zone == null || ref == null || ref.isEmpty()) return;
        ItemStack copy = ref.copyWithCount(1);
        zone.queue.add(new ZoneStore.QueuedTake(copy, Math.max(1, amount), all));
        status = "已加入队列: " + copy.getHoverName().getString()
                + (all ? " × 全部" : " × " + amount) + " → 前往「" + zone.name + "」自动取出";
        ZoneStore.save(mc);
    }

    private void maybeAutoRescan(Minecraft mc) {
        int sec = OmniConfig.get().autoRescanSeconds;
        if (sec <= 0 || activeZone == null || mc.screen != null || mc.player == null) return;
        long now = System.currentTimeMillis();
        if (now - lastAutoScanAt < sec * 1000L) return;
        if (mc.player.isShiftKeyDown()) return;
        lastAutoScanAt = now;
        beginScan(mc);
    }

    private void processQueue(Minecraft mc) {
        if (activeZone == null || mc.player == null) return;
        if (mc.screen != null && !(mc.screen instanceof TerminalScreen)) return;
        if (mc.player.isShiftKeyDown()) return;
        if (!activeZone.queue.isEmpty()) {
            if (snapshots.isEmpty() && pendingScan.isEmpty()) {
                // 该分区还没有缓存：先扫描一次，扫完后再继续队列
                status = "为队列扫描分区「" + activeZone.name + "」...";
                afterScanAction = () -> processQueueDirect(mc);
                beginScan(mc);
                return;
            }
            processQueueDirect(mc);
            return;
        }
        // 当前分区自己的队列空了：其它分区队列里如果物品就在当前分区的容器里，也顺手拿
        for (ZoneStore.Zone z : ZoneStore.zonesFor(mc)) {
            if (z == activeZone) continue;
            for (int i = 0; i < z.queue.size(); i++) {
                ZoneStore.QueuedTake q = z.queue.get(i);
                if (snapshotHasItemAnywhere(q.ref())) {
                    z.queue.remove(i);
                    ZoneStore.requestSave(mc);
                    requestTake(mc, q.ref(), q.all() ? 0 : q.amount(), q.all());
                    queueRetry = q;
                    queueRetryZone = z;
                    return;
                }
            }
        }
    }

    private boolean snapshotHasItemAnywhere(ItemStack ref) {
        for (Snapshot s : snapshots.values()) {
            for (ItemStack st : s.slots()) {
                if (!st.isEmpty() && ItemStack.isSameItemSameComponents(st, ref)) return true;
            }
        }
        return false;
    }

    /** 手动清空所有分区的取物队列，并取消定位目标。 */
    public void clearQueues(Minecraft mc) {
        int n = 0;
        for (ZoneStore.Zone z : ZoneStore.zonesFor(mc)) {
            n += z.queue.size();
            z.queue.clear();
        }
        locateZoneId = null;
        locateItem = ItemStack.EMPTY;
        boolean wasQueuedTake = mode == Mode.TAKING && queueRetry != null;
        if (wasQueuedTake) cancel(mc);
        queueRetry = null;
        queueRetryZone = null;
        ZoneStore.save(mc);
        status = n > 0 ? "已清空队列（" + n + " 项）" + (wasQueuedTake ? "，并取消了正在进行的取物" : "")
                : (wasQueuedTake ? "已取消正在进行的队列取物" : "队列本来就是空的");
    }

    private void processQueueDirect(Minecraft mc) {
        if (activeZone == null || activeZone.queue.isEmpty() || mode != Mode.IDLE) return;
        ZoneStore.QueuedTake q = activeZone.queue.remove(0);
        requestTake(mc, q.ref(), q.all() ? 0 : q.amount(), q.all());
        queueRetry = q;
        queueRetryZone = activeZone;
        ZoneStore.save(mc);
    }

    public String locateZoneId() { return locateZoneId; }
    public ItemStack locateItem() { return locateItem; }

    /** 从全局视图"定位"到某分区的某物品：到达该分区后自动选中它所在的容器。 */
    public void setLocate(ZoneStore.Zone z, ItemStack item) {
        if (z == null || item == null || item.isEmpty()) return;
        locateZoneId = z.id;
        locateItem = item.copyWithCount(1);
        status = "定位: " + item.getHoverName().getString() + " → 前往「" + z.name + "」";
    }

    public static String containerKey(Minecraft mc, BlockPos pos) {
        return ZoneStore.worldKey(mc) + "|" + ZoneStore.dimensionKey(mc) + "|"
                + pos.getX() + "," + pos.getY() + "," + pos.getZ();
    }

    public static String containerNote(Minecraft mc, BlockPos pos) {
        if (mc == null || pos == null) return "";
        return OmniConfig.get().containerNotes.getOrDefault(containerKey(mc, pos), "");
    }

    public static void setContainerNote(Minecraft mc, BlockPos pos, String note) {
        if (mc == null || pos == null) return;
        if (note == null || note.isBlank()) OmniConfig.get().containerNotes.remove(containerKey(mc, pos));
        else OmniConfig.get().containerNotes.put(containerKey(mc, pos), note.trim());
        OmniConfig.save();
        invalidateCachesStatic();
    }

    private static void invalidateCachesStatic() {
        StorageService s = INSTANCE;
        s.aggCacheAt = 0;
        s.containerCacheAt = 0;
    }

    /** 潜影盒内容预览行（物品提示用）。 */
    public static List<Component> shulkerPreview(ItemStack st) {
        List<Component> out = new ArrayList<>();
        if (st == null || st.isEmpty()) return out;
        try {
            var contents = st.get(net.minecraft.core.component.DataComponents.CONTAINER);
            if (contents == null) return out;
            Map<Item, Long> counts = new LinkedHashMap<>();
            contents.allItemsCopyStream().forEach(s -> {
                if (s != null && !s.isEmpty()) counts.merge(s.getItem(), (long) s.getCount(), Long::sum);
            });
            if (counts.isEmpty()) return out;
            StringBuilder sb = new StringBuilder("内容: ");
            int n = 0;
            for (Map.Entry<Item, Long> e : counts.entrySet()) {
                if (n >= 6) { sb.append("…"); break; }
                if (n > 0) sb.append("、");
                sb.append(new ItemStack(e.getKey()).getHoverName().getString()).append("×").append(e.getValue());
                n++;
            }
            out.add(Component.literal(sb.toString()));
        } catch (Exception ignored) {
        }
        return out;
    }

    public BlockPos selectedContainer() { return selectedContainer; }
    public void selectContainer(BlockPos pos) { selectedContainer = pos; }
    public BlockPos hoveredContainer() { return hoveredContainer; }
    public void setHoveredContainer(BlockPos pos) { hoveredContainer = pos; }
    public List<LogEntry> log() { return opLog; }

    /** 当前分区内的容器列表（容器视图用）。 */
    public List<ContainerEntry> zoneContainers(Minecraft mc) {
        long now = System.currentTimeMillis();
        if (containerCache != null && now - containerCacheAt < 300) return containerCache;
        containerCacheAt = now;
        List<ContainerEntry> out = new ArrayList<>();
        Vec3 p = mc.player != null ? mc.player.position() : Vec3.ZERO;
        for (Map.Entry<BlockPos, Snapshot> e : snapshots.entrySet()) {
            Snapshot s = e.getValue();
            int count = 0;
            for (ItemStack st : s.slots()) {
                if (!st.isEmpty()) count += st.getCount();
            }
            BlockPos pos = e.getKey();
            ItemStack icon = mc.level == null ? ItemStack.EMPTY
                    : new ItemStack(mc.level.getBlockState(pos).getBlock().asItem());
            out.add(new ContainerEntry(pos, s.label(), icon, count, s.slots().size(),
                    p.distanceTo(Vec3.atCenterOf(pos)), containerNote(mc, pos)));
        }
        out.sort(Comparator.comparingDouble(ContainerEntry::dist));
        containerCache = out;
        return out;
    }

    public List<ItemStack> containerContents(BlockPos pos) {
        Snapshot s = snapshots.get(pos);
        if (s == null) return List.of();
        List<ItemStack> out = new ArrayList<>();
        for (ItemStack st : s.slots()) {
            if (!st.isEmpty()) out.add(st);
        }
        return out;
    }

    private void addLog(String kind, ItemStack ref, long count, BlockPos pos) {
        if (ref == null || ref.isEmpty() || count <= 0) return;
        opLog.add(0, new LogEntry(System.currentTimeMillis(), kind, ref.copyWithCount(1), count, pos));
        while (opLog.size() > 24) opLog.remove(opLog.size() - 1);
    }

    /** 撤销最近一次存入：从当时存入的容器把东西取回来。 */
    public void undoLastDeposit(Minecraft mc) {
        if (mc.player == null) return;
        if (mode != Mode.IDLE) {
            pendingRequests.add(() -> undoLastDeposit(mc));
            return;
        }
        if (lastDepositEntries.isEmpty()) {
            status = "没有可撤销的存入";
            return;
        }
        List<LogEntry> entries = new ArrayList<>(lastDepositEntries);
        lastDepositEntries.clear();
        long total = 0;
        for (LogEntry e : entries) {
            requestTakeFrom(mc, e.pos(), e.ref(), (int) Math.min(Integer.MAX_VALUE, e.count()), false);
            total += e.count();
            addLog("撤销", e.ref(), e.count(), e.pos());
        }
        status = "撤销存入：从 " + entries.size() + " 个容器取回 " + total + " 个";
    }

    /** 其它分区里某物品的总数（合成缺料提示用）。 */
    public long countInOtherZones(Minecraft mc, Item item) {
        long n = 0;
        for (ZoneStore.Zone z : ZoneStore.zonesFor(mc)) {
            if (activeZone != null && activeZone.id.equals(z.id)) continue;
            for (Snapshot s : z.snapshots.values()) {
                for (ItemStack st : s.slots()) {
                    if (!st.isEmpty() && st.getItem() == item) n += st.getCount();
                }
            }
        }
        return n;
    }

    /** 其它分区里某物品所在的分区名与数量（第一个有货的分区）。 */
    public String whereInOtherZones(Minecraft mc, Item item) {
        for (ZoneStore.Zone z : ZoneStore.zonesFor(mc)) {
            if (activeZone != null && activeZone.id.equals(z.id)) continue;
            long n = 0;
            for (Snapshot s : z.snapshots.values()) {
                for (ItemStack st : s.slots()) {
                    if (!st.isEmpty() && st.getItem() == item) n += st.getCount();
                }
            }
            if (n > 0) return z.name + " " + n;
        }
        return "";
    }

    private BlockPos findContainerWith(ItemStack ref) {
        for (Map.Entry<BlockPos, Snapshot> e : snapshots.entrySet()) {
            for (ItemStack st : e.getValue().slots()) {
                if (!st.isEmpty() && ItemStack.isSameItemSameComponents(st, ref)) return e.getKey();
            }
        }
        return null;
    }

    /** 从其它分区把某物品加入取物队列（合成补料用），返回加入的数量。 */
    public int queueItemFromOtherZones(Minecraft mc, Item item, int amount) {
        if (mc.player == null || amount <= 0) return 0;
        for (GlobalItem gi : otherZoneItems(mc, "")) {
            if (gi.icon().getItem() == item) {
                ZoneStore.Zone z = ZoneStore.findById(gi.primaryZoneId());
                if (z != null) {
                    queueTake(mc, z, gi.icon(), amount, false);
                    return amount;
                }
            }
        }
        return 0;
    }

    /** 搜索词匹配到的容器（用于世界内高亮）。 */
    public Set<BlockPos> matchingContainers(String query) {
        long now = System.currentTimeMillis();
        if (query.equals(matchCacheQuery) && now - matchCacheAt < 400) return matchCacheSet;
        matchCacheQuery = query;
        matchCacheAt = now;
        String[] tokens = tokens(query);
        Set<BlockPos> out = new HashSet<>();
        if (tokens.length > 0) {
            for (Map.Entry<BlockPos, Snapshot> e : snapshots.entrySet()) {
                for (ItemStack st : e.getValue().slots()) {
                    if (st.isEmpty()) continue;
                    if (matches(tokens, searchTextFor(st), "")) {
                        out.add(e.getKey());
                        break;
                    }
                }
            }
        }
        matchCacheSet = out;
        return out;
    }

    /** 所有分区缓存 + 当前位置（未分区）容器的聚合列表（全局视图用）。 */
    public List<GlobalItem> globalItems(Minecraft mc, String query) {
        long now = System.currentTimeMillis();
        if (aggCacheGlobal != null && query.equals(aggCacheQuery) && now - aggCacheAt < 300) return aggCacheGlobal;
        recomputeAgg(mc, query);
        return aggCacheGlobal;
    }

    private void recomputeAgg(Minecraft mc, String query) {
        aggCacheQuery = query;
        aggCacheAt = System.currentTimeMillis();
        aggCacheGlobal = aggregateZones(mc, query, false);
        aggCacheOther = aggregateZones(mc, query, true);
    }

    private void invalidateCaches() {
        aggCacheAt = 0;
        containerCacheAt = 0;
    }

    /** 除当前所在分区外的其它分区物品（当前分区视图搜不到时用于指引前往其它分区）。 */
    public List<GlobalItem> otherZoneItems(Minecraft mc, String query) {
        long now = System.currentTimeMillis();
        if (aggCacheOther != null && query.equals(aggCacheQuery) && now - aggCacheAt < 300) return aggCacheOther;
        recomputeAgg(mc, query);
        return aggCacheOther;
    }

    private List<GlobalItem> aggregateZones(Minecraft mc, String query, boolean excludeActive) {
        String[] tokens = tokens(query);
        List<ItemStack> icons = new ArrayList<>();
        List<String> search = new ArrayList<>();
        List<Map<String, Long>> byZone = new ArrayList<>();
        List<Long> totals = new ArrayList<>();
        Map<String, String> zoneNames = new LinkedHashMap<>();
        Map<String, Double> zoneDist = new LinkedHashMap<>();
        Vec3 ppos = mc.player != null ? mc.player.position() : Vec3.ZERO;
        List<ZoneStore.Zone> zones = ZoneStore.zonesFor(mc);
        for (ZoneStore.Zone z : zones) {
            if (excludeActive && activeZone != null && activeZone.id.equals(z.id)) continue;
            zoneNames.put(z.id, z.name);
            zoneDist.put(z.id, ppos.distanceToSqr(z.x + 0.5, z.y, z.z + 0.5));
            boolean isActive = activeZone != null && activeZone.id.equals(z.id);
            Map<BlockPos, Snapshot> snaps = isActive ? snapshots : z.snapshots;
            accumulate(snaps, z.id, icons, search, byZone, totals);
        }
        if (!excludeActive && activeZone == null && !snapshots.isEmpty()) {
            zoneNames.put("current", "当前位置");
            zoneDist.put("current", 0.0);
            accumulate(snapshots, "current", icons, search, byZone, totals);
        }
        List<GlobalItem> out = new ArrayList<>();
        for (int i = 0; i < icons.size(); i++) {
            if (!matchesQuery(tokens, search.get(i), totals.get(i), true)) continue;
            Map<String, Long> zmap = byZone.get(i);
            List<Map.Entry<String, Long>> ents = new ArrayList<>(zmap.entrySet());
            // 摘要按数量从多到少；队列目标选离玩家最近且有该物品的分区（避免被指引到很远的区）
            List<Map.Entry<String, Long>> byDist = new ArrayList<>(zmap.entrySet());
            byDist.sort((a, b) -> {
                double da = zoneDist.getOrDefault(a.getKey(), Double.MAX_VALUE);
                double db = zoneDist.getOrDefault(b.getKey(), Double.MAX_VALUE);
                int c = Double.compare(da, db);
                return c != 0 ? c : Long.compare(b.getValue(), a.getValue());
            });
            String primary = byDist.isEmpty() ? null : byDist.get(0).getKey();
            ents.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, Long> e : ents) {
                String zn = zoneNames.getOrDefault(e.getKey(), e.getKey());
                if (sb.length() > 0) sb.append("、");
                sb.append(zn).append("(").append(e.getValue()).append(")");
                if (sb.length() > 24) {
                    sb.append("…");
                    break;
                }
            }
            if (primary == null) continue;
            ItemStack icon = icons.get(i);
            out.add(new GlobalItem(icon, icon.getHoverName(), totals.get(i), sb.toString(), primary, search.get(i),
                    OmniConfig.get().favorites.contains(favKey(icon))));
        }
        sortEntries(out, GlobalItem::favorite, GlobalItem::total, GlobalItem::name);
        return out;
    }

    private static void accumulate(Map<BlockPos, Snapshot> snaps, String zoneId,
                                   List<ItemStack> icons, List<String> search,
                                   List<Map<String, Long>> byZone, List<Long> totals) {
        for (Snapshot snap : snaps.values()) {
            for (ItemStack st : snap.slots()) {
                if (st.isEmpty()) continue;
                int idx = -1;
                for (int i = 0; i < icons.size(); i++) {
                    if (ItemStack.isSameItemSameComponents(icons.get(i), st)) {
                        idx = i;
                        break;
                    }
                }
                if (idx < 0) {
                    icons.add(st.copyWithCount(1));
                    search.add(searchTextFor(st));
                    byZone.add(new LinkedHashMap<>());
                    totals.add(0L);
                    idx = icons.size() - 1;
                }
                byZone.get(idx).merge(zoneId, (long) st.getCount(), Long::sum);
                totals.set(idx, totals.get(idx) + st.getCount());
            }
        }
    }

    private static String searchTextFor(ItemStack st) {
        StringBuilder sb = new StringBuilder();
        sb.append(st.getHoverName().getString().toLowerCase(Locale.ROOT)).append(' ');
        var id = BuiltInRegistries.ITEM.getKey(st.getItem());
        sb.append(id.toString().toLowerCase(Locale.ROOT)).append(' ');
        sb.append('@').append(id.getNamespace().toLowerCase(Locale.ROOT)).append(' ');
        try {
            st.getItem().builtInRegistryHolder().tags().forEach(t ->
                    sb.append('#').append(t.location().getPath().toLowerCase(Locale.ROOT)).append(' '));
        } catch (Exception ignored) {
        }
        for (Holder<Enchantment> h : st.getEnchantments().keySet()) {
            sb.append(h.value().description().getString().toLowerCase(Locale.ROOT)).append(' ');
            h.unwrapKey().ifPresent(k -> sb.append(k.identifier().toString().toLowerCase(Locale.ROOT)).append(' '));
        }
        return sb.toString();
    }

    private boolean snapshotHasItem(BlockPos pos, ItemStack ref) {
        Snapshot s = snapshots.get(pos);
        if (s == null) return false;
        for (ItemStack st : s.slots()) {
            if (!st.isEmpty() && ItemStack.isSameItemSameComponents(st, ref)) return true;
        }
        return false;
    }

    private boolean snapshotHasSpace(BlockPos pos, ItemStack ref) {
        Snapshot s = snapshots.get(pos);
        if (s == null) return false;
        for (ItemStack st : s.slots()) {
            if (st.isEmpty()) return true;
            if (ItemStack.isSameItemSameComponents(st, ref) && st.getCount() < st.getMaxStackSize()) return true;
        }
        return false;
    }

    private boolean snapshotHasNeeded(BlockPos pos) {
        Snapshot s = snapshots.get(pos);
        if (s == null) return false;
        for (ItemStack st : s.slots()) {
            if (!st.isEmpty() && craftCollectNeed.containsKey(st.getItem())) return true;
        }
        return false;
    }

    private static boolean shareChestTracker() {
        return OmniConfig.get().shareChestTrackerCache && FabricLoader.getInstance().isModLoaded("chesttracker");
    }

    // ------------------------------------------------------------------ 背包光标交互（像原版背包一样在鼠标上拿着物品）

    public ItemStack carried(Minecraft mc) {
        return mc.player == null ? ItemStack.EMPTY : mc.player.inventoryMenu.getCarried();
    }

    public boolean isCarrying(Minecraft mc) {
        return !carried(mc).isEmpty();
    }

    /** 背包索引 0-35 → inventoryMenu 槽位号（9-35 主背包，36-44 快捷栏）。 */
    public static int invMenuSlot(int invIndex) {
        return invIndex < 9 ? 36 + invIndex : invIndex;
    }

    /** 光标点击背包槽位：button 0 左键，1 右键（左键放下全部/交换，右键放一个）。 */
    public void cursorClick(Minecraft mc, int invIndex, int button) {
        if (mc.player == null) return;
        mc.gameMode.handleContainerInput(mc.player.inventoryMenu.containerId, invMenuSlot(invIndex), button,
                ContainerInput.PICKUP, mc.player);
    }

    /** 一键整理背包：先把同种物品合并堆叠，再按名称排序（主背包 + 快捷栏 0..35 一起排）。 */
    public void organizeInventory(Minecraft mc) {
        if (mc.player == null) return;
        if (mode != Mode.IDLE) {
            pendingRequests.add(() -> organizeInventory(mc));
            return;
        }
        if (isCarrying(mc)) returnCarriedToInventory(mc);
        // 1) 合并同类堆
        for (int i = 0; i < 36; i++) {
            ItemStack a = mc.player.getInventory().getItem(i);
            if (a.isEmpty() || a.getCount() >= a.getMaxStackSize()) continue;
            for (int j = 0; j < 36; j++) {
                if (j == i) continue;
                ItemStack b = mc.player.getInventory().getItem(j);
                if (b.isEmpty() || !ItemStack.isSameItemSameComponents(a, b)) continue;
                if (b.getCount() >= b.getMaxStackSize()) continue;
                cursorClick(mc, i, 0);
                cursorClick(mc, j, 0);
                if (!mc.player.inventoryMenu.getCarried().isEmpty()) cursorClick(mc, i, 0);
                break;
            }
        }
        // 2) 按名称排序
        List<ItemStack> desired = new ArrayList<>();
        for (int i = 0; i < 36; i++) {
            ItemStack st = mc.player.getInventory().getItem(i);
            if (!st.isEmpty()) desired.add(st.copy());
        }
        desired.sort(Comparator.comparing(s -> s.getHoverName().getString().toLowerCase(Locale.ROOT)));
        for (int p = 0; p < 36; p++) {
            ItemStack want = p < desired.size() ? desired.get(p) : ItemStack.EMPTY;
            ItemStack cur = mc.player.getInventory().getItem(p);
            if (sameStack(want, cur)) continue;
            if (want.isEmpty()) {
                int q = -1;
                for (int k = p + 1; k < 36; k++) {
                    if (!mc.player.getInventory().getItem(k).isEmpty()) { q = k; break; }
                }
                if (q < 0) break;
                swapSlots(mc, p, q);
            } else {
                int q = -1;
                for (int k = p + 1; k < 36; k++) {
                    if (sameStack(want, mc.player.getInventory().getItem(k))) { q = k; break; }
                }
                if (q < 0) {
                    for (int k = p + 1; k < 36; k++) {
                        ItemStack cand = mc.player.getInventory().getItem(k);
                        if (!cand.isEmpty() && ItemStack.isSameItemSameComponents(want, cand)) { q = k; break; }
                    }
                }
                if (q < 0) continue;
                swapSlots(mc, p, q);
            }
        }
        status = "背包已整理";
    }

    private static boolean sameStack(ItemStack a, ItemStack b) {
        if (a.isEmpty() && b.isEmpty()) return true;
        if (a.isEmpty() || b.isEmpty()) return false;
        return ItemStack.isSameItemSameComponents(a, b) && a.getCount() == b.getCount();
    }

    private void swapSlots(Minecraft mc, int a, int b) {
        ItemStack sa = mc.player.getInventory().getItem(a);
        ItemStack sb = mc.player.getInventory().getItem(b);
        if (sa.isEmpty() && sb.isEmpty()) return;
        if (sa.isEmpty()) {
            cursorClick(mc, b, 0);
            cursorClick(mc, a, 0);
        } else if (sb.isEmpty()) {
            cursorClick(mc, a, 0);
            cursorClick(mc, b, 0);
        } else {
            cursorClick(mc, a, 0);
            cursorClick(mc, b, 0);
            cursorClick(mc, a, 0);
        }
    }

    /** 把光标上的物品放回背包：优先合并同类未满堆，其次空槽；背包满则丢到地上。 */
    public void returnCarriedToInventory(Minecraft mc) {
        if (mc.player == null) return;
        ItemStack carried = mc.player.inventoryMenu.getCarried();
        if (carried.isEmpty()) return;
        int target = -1;
        for (int i = 9; i <= 44; i++) {
            ItemStack st = mc.player.inventoryMenu.slots.get(i).getItem();
            if (!st.isEmpty() && ItemStack.isSameItemSameComponents(st, carried) && st.getCount() < st.getMaxStackSize()) {
                target = i;
                break;
            }
        }
        if (target < 0) {
            for (int i = 9; i <= 44; i++) {
                if (mc.player.inventoryMenu.slots.get(i).getItem().isEmpty()) {
                    target = i;
                    break;
                }
            }
        }
        int containerId = mc.player.inventoryMenu.containerId;
        if (target >= 0) {
            mc.gameMode.handleContainerInput(containerId, target, 0, ContainerInput.PICKUP, mc.player);
        } else {
            mc.gameMode.handleContainerInput(containerId, -999, 0, ContainerInput.PICKUP, mc.player);
        }
    }

    /** 从终端拿物品：all=true 直接放进背包；否则先拿进背包，再"拿到鼠标上"（像背包里拾起一样）。 */
    public void requestTakeToCursor(Minecraft mc, ItemStack reference, int amount, boolean all) {
        if (reference == null || reference.isEmpty() || mc.player == null) return;
        if (mode != Mode.IDLE) {
            ItemStack copy = reference.copy();
            pendingRequests.add(() -> requestTakeToCursor(mc, copy, amount, all));
            return;
        }
        if (isCarrying(mc)) returnCarriedToInventory(mc);
        if (all) {
            beginTake(mc, reference, Long.MAX_VALUE, true);
            pendingPickupRef = ItemStack.EMPTY;
        } else {
            beginTake(mc, reference, amount, false);
            pendingPickupRef = reference.copyWithCount(1);
        }
        mode = Mode.TAKING;
        status = "拿取中...";
    }

    private void pickUpPending(Minecraft mc) {
        ItemStack ref = pendingPickupRef;
        pendingPickupRef = ItemStack.EMPTY;
        if (ref.isEmpty() || mc.player == null || isCarrying(mc)) return;
        for (int i = 9; i <= 44; i++) {
            ItemStack st = mc.player.inventoryMenu.slots.get(i).getItem();
            if (!st.isEmpty() && ItemStack.isSameItemSameComponents(st, ref)) {
                mc.gameMode.handleContainerInput(mc.player.inventoryMenu.containerId, i, 0, ContainerInput.PICKUP, mc.player);
                return;
            }
        }
    }

    // ------------------------------------------------------------------ mixin 回调

    public boolean claimMenu(Minecraft mc, MenuType<?> type, int containerId) {
        if (session != null && session.claim(mc, type, containerId)) {
            lastOpenAttemptAt = 0;
            return true;
        }
        // 迟到的打开界面（例如超时后才到达的 OpenScreen）：直接吞掉并立即关闭，
        // 避免把终端界面顶成原版容器界面。
        long now = System.currentTimeMillis();
        if (mc.player != null && now - lastOpenAttemptAt < 5000
                && ((mc.screen != null && !(mc.screen instanceof AbstractContainerScreen)) || mode != Mode.IDLE)) {
            AbstractContainerMenu late = type.create(containerId, mc.player.getInventory());
            if (late != null) {
                mc.player.containerMenu = late;
                mc.player.connection.send(new ServerboundContainerClosePacket(containerId));
                markClosed(containerId);
                return true;
            }
        }
        return false;
    }

    public void noteOpenAttempt() {
        lastOpenAttemptAt = System.currentTimeMillis();
    }

    public void onContainerPacket() {
        lastContainerPacketAt = System.currentTimeMillis();
    }

    public void onContentSynced(int containerId) {
        if (session != null) session.onContentSynced(containerId);
    }

    public boolean onServerClosedMenu(Minecraft mc, int containerId) {
        long now = System.currentTimeMillis();
        if (session != null && session.matches(containerId)) {
            session.onServerClosed(mc);
            return true;
        }
        if (containerId == lastClosedId && now - lastClosedAt < 3000) {
            lastClosedId = -1;
            return true;
        }
        return false;
    }

    public void markClosed(int containerId) {
        lastClosedId = containerId;
        lastClosedAt = System.currentTimeMillis();
    }
}
