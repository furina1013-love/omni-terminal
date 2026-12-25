package com.omniterm;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.Reader;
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
    /** 扫描半径上限（方块）；实际取 min(该值, 玩家交互距离 - 0.35)。 */
    public double scanRadius = 4.5;
    /** 是否在终端底部显示玩家背包面板（点击槽位可存入附近容器）。 */
    public boolean showInventory = true;
    /** 是否显示合成页签。 */
    public boolean showCraftingTab = true;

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
        scanRadius = Math.max(1.0, Math.min(8.0, scanRadius));
    }
}
