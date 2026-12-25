# Omni Terminal（全息终端）

Minecraft Java 版 **26.1.2** 的 **Fabric 客户端模组**：扫描附近容器，按键打开 AE2 风格的终端界面搜索并拿取物品；安装了 [快捷潜影盒 (QuickShulker)](https://www.curseforge.com/minecraft/mc-mods/quickshulker) 且附近有工作台时，终端还可以合成。

> 客户端模组：只需装在客户端，原版 / 任何服务端都能用（不需要服务端安装本模组）。

## 功能

- **扫描附近容器**：按下按键（默认 `G`）后，依次"后台"打开附近（交互距离内）所有带物品栏的方块：箱子、陷阱箱、木桶、潜影盒、漏斗、发射器、投掷器、熔炉、烟熏炉、高炉、酿造台、合成器、书架……以及**任何实现了原版 `Container` 接口的模组容器**（联动各模组存储方块，无需逐个适配）。
- **AE 风格终端**：搜索框（支持按物品名与注册名 `mod:item` 搜索，可多关键词）、物品网格与数量、滚轮翻页、物品悬浮提示、状态区（扫描进度 / 在线容器数 / 快捷潜影盒与工作台检测）。
- **拿取物品**：左键拿取一组（最多 64 个）、右键拿取 1 个、Shift+左键尽可能多地拿取。全部通过原版容器点击完成，物品数量不会凭空产生或消失。
- **合成**（可选）：需要安装 **快捷潜影盒**（mod id `quickshulker`）并且附近有**工作台**。合成页列出配方书中的 3x3 配方，材料来自附近容器 + 玩家背包；左键合成一次，Shift+左键合成到材料用尽。执行方式：先把材料从容器拿进背包，再打开工作台用原版"填充配方"放置材料并取出成品。
- **玩家背包面板**：终端底部显示你的背包（3 行背包 + 快捷栏）。左键背包槽位把整组存入附近容器，右键存入 1 个，Shift+左键把背包里所有同类物品存入；优先放进已有同类物品的容器。
- **重新扫描**：终端右侧"重新扫描"按钮。
- **配置文件**：`config/omni-terminal.json`（首次打开终端时自动生成，每次打开终端重新读取）：

```json
{
  "guiOffsetX": 0,
  "guiOffsetY": 0,
  "gridColumns": 9,
  "gridRows": 5,
  "scanRadius": 4.5,
  "showInventory": true,
  "showCraftingTab": true
}
```

| 字段 | 说明 |
|---|---|
| `guiOffsetX` / `guiOffsetY` | 面板相对屏幕中心的偏移（GUI 像素，可正可负），用于微调界面位置 |
| `gridColumns` / `gridRows` | 物品网格列数（5-12）与行数（3-8），面板尺寸随之变化 |
| `scanRadius` | 扫描半径上限（方块，1-8）；实际取它与玩家交互距离的较小值 |
| `showInventory` | 是否显示底部背包面板 |
| `showCraftingTab` | 是否显示合成页签 |

## 操作

| 操作 | 效果 |
|---|---|
| `G`（可在 选项 → 控制 修改） | 打开终端并扫描附近容器 |
| 左键物品 | 拿取一组 |
| 右键物品 | 拿取 1 个 |
| Shift + 左键物品 | 拿取该物品直到背包满 |
| 左键背包槽位 | 把这一组存入附近容器 |
| 右键背包槽位 | 存入 1 个 |
| Shift + 左键背包槽位 | 把背包里所有同类物品存入附近容器 |
| 滚轮 | 翻页 |
| `Esc` | 关闭终端（进行中的任务会被取消，菜单会正确关闭） |
| 合成页 左键 / Shift+左键 | 合成一次 / 合成到材料用尽 |

## 构建

需要 JDK 25（26.x 线要求 Java 25；Gradle 通过 toolchain 声明）。

```bash
./gradlew build
# 产物: build/libs/omni-terminal-<version>.jar
```

- Loom 1.17.21 / Fabric Loader 0.20.1 / Fabric API 0.155.5+26.1.2，无混淆线（mojmap，26.1 起官方不混淆）。
- `build.gradle` 里额外声明了 `MavenCentralLWJGL` 仓库与 `https://libraries.minecraft.net`：26.1.2 的 `lwjgl-freetype:3.4.1-mojang-*` 只在 Mojang 仓库里，而 Loom 默认把 `org.lwjgl` 独占在 Maven Central。

## 安装

把 `build/libs/omni-terminal-<version>.jar` 放进 `mods/` 目录（需要 Fabric Loader 与 Fabric API）。

## 实现说明

- 扫描与操作全部通过客户端原版交互完成：`MultiPlayerGameMode.useItemOn` 打开方块 → 两个客户端 Mixin 拦截原版界面（`MenuScreens.create`）并接管菜单（`ClientPacketListener.handleContainerContent/handleContainerClose`）→ 等待内容同步 → 读取槽位 / 发送容器点击 → 关闭。
- 界面与思路参考了 CurseForge 上的 [Storage Terminal](https://www.curseforge.com/minecraft/mc-mods/storage-terminal) 与 [QuickShulker](https://www.curseforge.com/minecraft/mc-mods/quickshulker)，**仅作为界面与交互参考，不是依赖**；代码为独立实现，未复制它们的源码。详见 `THIRD_PARTY_NOTICES.md`。

## 已知限制

- 只能在**客户端**生效；需要服务端允许正常容器交互（受保护的区域/反作弊插件会拦截）。
- 扫描需要逐个打开容器，容器多时会花几秒；终端会显示扫描进度。
- 合成目前只处理工作台配方（有序/无序），需要配方书已同步到客户端。
- 双箱按一个容器处理；潜影盒按"已放置在世界中的方块"处理。

## 许可证

MIT，见 [LICENSE](LICENSE)。
