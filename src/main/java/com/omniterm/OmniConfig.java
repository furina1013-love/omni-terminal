package com.omniterm;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.Reader;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/**
 * 客户端配置文件 config/omni-terminal.json。
 * 每次按快捷键打开终端时会重新读取，改完配置无需重启游戏。
 */
public final class OmniConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static OmniConfig instance = new OmniConfig();

    /** 终端面板相对屏幕中心的偏移（GUI 像素，可正可负）。 */
    public int guiOffsetX = 0;
    public int guiOffsetY = 0;
    /** 物品网格列数（5-12）与行数（3-8）。 */
    public int gridColumns = 9;
    public int gridRows = 5;
    /** 扫描半径上限（方块，0-64）。0（默认）= 与玩家交互距离同步；>0 = 在交互距离内的额外上限。 */
    public double scanRadius = 0.0;
    /** true（默认）：只扫描服务端会接受交互的容器（复用 isWithinBlockInteractionRange(pos, 1.0)，与改手长/交互距离模组自动同步）；false：忽略交互距离，只按 scanRadius 尝试（0 时仍跟随交互距离）。 */
    public boolean respectInteractionRange = true;
    /** true：每次打开终端都重新遍历容器；false：先用上次缓存，点"重新扫描"才刷新。 */
    public boolean rescanOnOpen = false;
    /** 打开单个容器/工作台的超时（毫秒，200-5000）。 */
    public int openTimeoutMs = 1500;
    /** 是否在终端底部显示玩家背包面板（点击可存入附近容器）。 */
    public boolean showInventory = true;
    /** 是否显示合成页签。 */
    public boolean showCraftingTab = true;
    /** 合成成品后：false 放进背包（默认），true 自动存入附近容器。 */
    public boolean craftOutputToContainer = false;
    /** 容器点击后等待服务端确认的 tick 数（0-10），网络延迟高时可调大。 */
    public int settleTicks = 2;
    /** 是否在世界内渲染每个分区的可交互范围线框（固定在分区锚点）。 */
    public boolean showZoneRange = true;
    /** 是否在世界中显示分区名标签。 */
    public boolean showZoneLabels = true;
    /** 合成页选择的合成数量（1-9999）。 */
    public int craftAmount = 1;
    /** false：数量按"合成次数"计；true：数量按"成品个数"计。 */
    public boolean craftAmountByItems = false;
    /** 合成页是否显示"可合成 N 次"。 */
    public boolean showCraftableCount = true;
    /** 合成页"可做"过滤：开启后配方列表只显示材料足够的配方。 */
    public boolean craftableOnly = false;
    /** 列表排序：0=名称，1=数量从多到少，2=数量从少到多。 */
    public int sortMode = 0;
    /** 收藏物品（key = 物品id|组件串），置顶显示。 */
    public java.util.List<String> favorites = new java.util.ArrayList<>();
    /** 收藏的合成配方（产物物品 id），置顶显示。 */
    public java.util.List<String> favoriteRecipes = new java.util.ArrayList<>();
    /** 搜索历史（最多 8 条）。 */
    public java.util.List<String> searchHistory = new java.util.ArrayList<>();
    /** 容器备注：key = 世界|维度|x,y,z，value = 备注名。 */
    public java.util.Map<String, String> containerNotes = new java.util.LinkedHashMap<>();
    /** 自动重扫间隔（秒，0 = 关闭）：在分区内空闲时每隔这么久静默重扫一次。 */
    public int autoRescanSeconds = 0;
    /** 上次停留的页签：0=物品，1=合成，2=容器。 */
    public int lastTab = 0;
    /** 智能创建分区时的安全边距（格）：只圈选距离 <= (交互上限 - 边距) 的容器，保证位置稍微走动也不会够不到（0-3）。 */
    public double zoneSafeMargin = 0.5;
    /** 分区自定范围上限（格，0 = 自动使用交互距离上限 blockInteractionRange + 1.0）；大于 0 时取 min(自定义, 交互上限)，可以更小。 */
    public double zoneCustomReach = 0.0;
    /** 合成材料变种偏好：key = 可替换材料组的物品 id 列表，value = 优先使用的物品 id 顺序。 */
    public Map<String, List<String>> craftPreferences = new LinkedHashMap<>();
    /** 合成时禁用的材料变种：key 同上，value = 禁用的物品 id 列表。 */
    public Map<String, List<String>> craftDisabled = new LinkedHashMap<>();
    /** 是否与 Chest Tracker（箱子追踪）共享缓存：开启后扫描优先读取其记忆，扫描/拿取/存入的新内容也会写回。需安装 chesttracker 模组。 */
    public boolean shareChestTrackerCache = false;

    public static OmniConfig get() {
        return instance;
    }

    public static void load() {
        Path path = FabricLoader.getInstance().getConfigDir().resolve("omni-terminal.json");
        OmniConfig cfg = new OmniConfig();
        try {
            boolean existed = Files.exists(path);
            if (existed) {
                try (Reader r = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                    OmniConfig parsed = GSON.fromJson(r, OmniConfig.class);
                    if (parsed != null) cfg = parsed;
                }
            }
            cfg.clamp();
            instance = cfg;
            if (!existed) {
                if (path.getParent() != null) Files.createDirectories(path.getParent());
                try (Writer w = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
                    GSON.toJson(cfg, w);
                }
            }
        } catch (Exception e) {
            OmniTerminal.LOGGER.warn("Failed to load {}, using defaults: {}", path, e.toString());
            cfg.clamp();
            instance = cfg;
        }
    }

    private void clamp() {
        gridColumns = Math.max(5, Math.min(12, gridColumns));
        gridRows = Math.max(3, Math.min(8, gridRows));
        scanRadius = Math.max(0.0, Math.min(64.0, scanRadius));
        openTimeoutMs = Math.max(800, Math.min(5000, openTimeoutMs));
        settleTicks = Math.max(0, Math.min(10, settleTicks));
        sortMode = Math.max(0, Math.min(2, sortMode));
        zoneSafeMargin = Math.max(0.0, Math.min(3.0, zoneSafeMargin));
        zoneCustomReach = Math.max(0.0, Math.min(10.0, zoneCustomReach));
        craftAmount = Math.max(1, Math.min(9999, craftAmount));
        if (favorites == null) favorites = new java.util.ArrayList<>();
        if (favoriteRecipes == null) favoriteRecipes = new java.util.ArrayList<>();
        if (searchHistory == null) searchHistory = new java.util.ArrayList<>();
        if (containerNotes == null) containerNotes = new java.util.LinkedHashMap<>();
        autoRescanSeconds = Math.max(0, Math.min(600, autoRescanSeconds));
        lastTab = Math.max(0, Math.min(2, lastTab));
        if (craftPreferences == null) craftPreferences = new LinkedHashMap<>();
        if (craftDisabled == null) craftDisabled = new LinkedHashMap<>();
    }

    /** 把当前配置写回 config/omni-terminal.json（Mod Menu 配置界面修改后调用）。 */
    public static void save() {
        Path path = FabricLoader.getInstance().getConfigDir().resolve("omni-terminal.json");
        try {
            if (path.getParent() != null) Files.createDirectories(path.getParent());
            try (Writer w = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
                GSON.toJson(instance, w);
            }
        } catch (Exception e) {
            OmniTerminal.LOGGER.warn("Failed to save {}: {}", path, e.toString());
        }
    }
}
