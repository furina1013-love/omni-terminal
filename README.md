# Omni Terminal（全息终端）

Minecraft Java 版 **26.1.2** 的 **Fabric 客户端模组**：扫描附近容器，按键打开 AE2 风格的终端界面搜索并拿取物品；安装了 [快捷潜影盒 (QuickShulker)](https://www.curseforge.com/minecraft/mc-mods/quickshulker) 且附近有工作台时，终端还可以合成。

> 客户端模组：只需装在客户端，原版 / 任何服务端都能用（不需要服务端安装本模组）。

## 功能

- **扫描附近容器**：按下按键（默认 `G`）后，依次"后台"打开附近所有带物品栏的方块：箱子、陷阱箱、木桶、潜影盒、漏斗、发射器、投掷器、熔炉、烟熏炉、高炉、酿造台、合成器、书架……以及**任何实现了原版 `Container` 接口的模组容器**（联动各模组存储方块，无需逐个适配）。
- **AE 风格终端**：搜索框（支持按物品名与注册名 `mod:item` 搜索，可多关键词）、物品网格与数量、滚轮翻页、物品悬浮提示、状态区（扫描进度 / 在线容器数 / 快捷潜影盒与工作台检测）。
- **拖动手势**：按住 Shift 在背包槽位上滑动 → 滑过的物品逐个存入附近容器；按住 Shift 在终端物品网格上滑动 → 滑过的物品全部拿进背包；手上有物品时在背包槽位上拖动 → 每个滑过的槽位放 1 个。
- **拿取物品（鼠标手势）**：左键把一组物品**拿到鼠标上**（像背包里拾起一样），之后点击背包槽位左键放下/合并/交换、右键放 1 个；右键终端物品拿 1 个到鼠标上；Shift+左键把尽可能多的物品直接放进背包。空手点击背包槽位左键拾起整组、右键拾起半组。关闭终端时鼠标上的物品会自动放回背包（背包满则丢在地上）。全部通过原版容器/背包点击完成，物品数量不会凭空产生或消失。
- **合成材料变种偏好**：合成页点击材料图标打开"合成材料变种"界面——可把某些变种设为**禁用**（合成时不用它），或用 **↑/↓** 调整**优先顺序**（优先消耗排在前面的变种）。设置按材料组保存到配置（`craftPreferences` / `craftDisabled`），合成规划、"可合成 N 次"与"有"数量都会按偏好计算。
- **合成**（可选）：需要安装 **快捷潜影盒**（mod id `quickshulker`）并且附近有**工作台**。合成页按产物去重列出配方书中的 3x3 配方；点击一个产物后，右侧显示材料图标、每种材料"需 X 有 Y"（已有数量来自附近容器 + 背包）、配方序号，同一产物有多个配方时用"切换配方"选择，再点"合成一次"或"合成全部"。合成页还有"成品 → 背包 / 成品 → 容器"开关，决定成品放进背包还是自动存入附近容器。执行方式：先把材料从容器拿进背包，再打开工作台用原版"填充配方"放置材料并取出成品。
- **存入路由**：存入（Shift 点击、拖动手势、合成成品进容器）时按优先级选择容器：① 原来拿出该物品的容器（哪里拿的放回哪里）→ ② 已有该物品且能继续堆叠的容器 → ③ 其他有空位的容器；已满的容器按快照直接跳过。
- **玩家背包面板**：终端底部显示你的背包（3 行背包 + 快捷栏）。左键背包槽位把整组存入附近容器，右键存入 1 个，Shift+左键把背包里所有同类物品存入；优先放进已有同类物品的容器。
- **JEI 集成**（可选）：安装 JEI 后，鼠标悬停在终端物品、合成结果或背包物品上，按 JEI 的 **R**（配方）/ **U**（用途）即可查看 JEI 配方，JEI 物品列表也会显示。未安装 JEI 不影响功能。
- **分区**：交互距离有限，所以按"分区"组织存储。站在要用终端的位置（例如房间中心）打开"分区管理"→"在此创建分区"，该点成为分区的入口锚点；站在锚点 2.5 格内即激活该分区，终端扫描/拿取/合成只针对这个分区。每个分区的容器缓存保存在 `config/omni-terminal-zones.json`（按存档/服务器和维度隔离），重启不丢。
- **全局视图与跨区取物队列**：不在分区内（或点终端顶部"视图"切换）时显示当前世界全部分区缓存的聚合物品；点击物品会加入目标分区的队列，**走到该分区入口后自动扫描并取出**。HUD 显示当前分区与队列目标的方向/距离。
- **范围显示**：每个分区在锚点处渲染固定的可交互范围线框（半径 = 创建分区时的交互距离上限），颜色对应分区颜色；用"分区管理"里的"范围显示"开关或配置 `showZoneRange` 控制。
- **重新扫描**：终端右侧"重新扫描"按钮。
- **配置文件**：`config/omni-terminal.json`（首次打开终端时自动生成，每次打开终端重新读取）：

```json
{
  "guiOffsetX": 0,
  "guiOffsetY": 0,
  "gridColumns": 9,
  "gridRows": 5,
  "scanRadius": 0.0,
  "respectInteractionRange": true,
  "rescanOnOpen": false,
  "openTimeoutMs": 600,
  "showInventory": true,
  "showCraftingTab": true,
  "craftOutputToContainer": false,
  "settleTicks": 2,
  "shareChestTrackerCache": false
}
```

| 字段 | 说明 |
|---|---|
| `guiOffsetX` / `guiOffsetY` | 面板相对屏幕中心的偏移（GUI 像素，可正可负），用于微调界面位置 |
| `gridColumns` / `gridRows` | 物品网格列数（5-12）与行数（3-8），面板尺寸随之变化 |
| `scanRadius` | 扫描半径上限（方块，0-64）。**0（默认）= 与交互距离同步**；>0 时作为交互距离内的额外上限 |
| `respectInteractionRange` | true（默认）：只扫描服务端会接受交互的容器（与服务端 UseItemOn 校验一致：`blockInteractionRange + 1.0`，改手长/交互距离后自动跟随）；false：忽略交互距离，只按 scanRadius 尝试（scanRadius=0 时仍跟随交互距离） |
| `rescanOnOpen` | true：每次打开终端都重新遍历容器；false（默认）：用上次缓存，点"重新扫描"才刷新 |
| `openTimeoutMs` | 打开单个容器的超时（毫秒，200-5000，默认 600），网络卡顿时可调大 |
| `showInventory` | 是否显示底部背包面板 |
| `showCraftingTab` | 是否显示合成页签 |
| `craftOutputToContainer` | 合成成品去向：false（默认）放进背包，true 自动存入附近容器（合成页也有同名开关按钮） |
| `settleTicks` | 容器点击后等待服务端确认的 tick 数（0-10，默认 2），延迟高可调大 |
| `craftAmount` / `craftAmountByItems` | 合成页"数量"的数值与单位（false=合成次数，true=成品个数） |
| `zoneCustomReach` | 分区自定范围上限（格，0=自动使用交互上限）；可设得更小，立即生效于重圈 |
| `zoneSafeMargin` | 智能创建分区时的安全边距（格，默认 0.5）：只圈选交互距离内留出该边距的容器 |
| `craftableOnly` | 合成页"可做"过滤：开启后配方列表只显示材料足够可合成的配方 |
| `showZoneRange` | 是否在世界内渲染分区的可交互范围线框（默认 true） |
| `showCraftableCount` | 合成页是否显示"可合成 N 次"（合成页也有"可做:开/关"按钮） |
| `shareChestTrackerCache` | 是否与 [Chest Tracker（箱子追踪）](https://modrinth.com/mod/chest-tracker-port) 共享缓存（默认 false）：开启后扫描优先用它的记忆库，读到的新内容也会写回；需安装 chesttracker 模组 |

> **配置模组兼容性**：配置文件是独立的 `config/omni-terminal.json`，不依赖 Cloth Config / YACL 等配置库，也不会与它们冲突（它们各自管理自己的配置文件）。安装 [Mod Menu](https://modrinth.com/mod/modmenu) 后，本模组会在模组列表显示"配置"按钮，提供游戏内配置界面；未安装 Mod Menu 时不影响任何功能。

## 操作

| 操作 | 效果 |
|---|---|
| `G`（可在 选项 → 控制 修改） | 打开终端并扫描附近容器 |
| 左键物品 | 把一组物品拿到鼠标上 |
| 右键物品 | 把 1 个物品拿到鼠标上 |
| Shift + 左键物品 | 把该物品尽可能多地直接放进背包 |
| 左键背包槽位（空手） | 拾起整组到鼠标上 |
| 右键背包槽位（空手） | 拾起半组到鼠标上 |
| 左键背包槽位（手上有物品） | 放下全部 / 合并 / 交换 |
| 右键背包槽位（手上有物品） | 放下 1 个 |
| Shift + 左键背包槽位（空手） | 把这一组物品存入附近容器 |
| Shift + 拖动（背包槽位） | 滑过的物品逐个存入附近容器 |
| Shift + 拖动（终端物品网格） | 滑过的物品全部拿进背包 |
| 拖动（手上有物品，背包槽位） | 左键拖动：平均分配；右键拖动：每个滑过的槽位放 1 个 |
| Shift + 左键背包槽位（手上有同种物品） | 把手上的和背包里所有同种物品一次性存入附近容器 |
| 中键 物品 / 配方 | 收藏（★ 置顶）；收藏保存在配置 `favorites` / `favoriteRecipes` |
| Ctrl + 左键 物品 | 加入 / 移出多选（青色边框），右下"拿取所选(N)"一次各取一组 |
| `/` | 聚焦搜索框；`↑` / `↓` 翻阅搜索历史，`Esc` 清空搜索 |
| 搜索框 | 支持 `@命名空间`、`#标签`、`>64` `>=64` `<10` `<=10` `=64` 数量筛选 |
| "容器"页签 | 列出分区容器，点击查看内容并在世界内高亮该容器 |
| "记录"按钮 | 操作记录（最近 24 条）与"撤销上次存入" |
| "存入背包全部"按钮 | 把背包里所有可存的物品依次存入附近容器 |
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
