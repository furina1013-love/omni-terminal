# ADR 0001：客户端存储终端的实现方式

- 状态：已采纳
- 日期：2026-12-25
- 适用范围：Minecraft Java 26.1.2 · Fabric · 客户端模组

## 背景

需要一个**仅客户端**的存储终端：按键扫描附近容器，用类似 AE2 的界面搜索/拿取物品；安装了快捷潜影盒（`quickshulker`）且附近有工作台时支持合成。要求能在原版服务端上工作，且界面与交互参考现有模组（Storage Terminal / QuickShulker）但**不依赖**它们。

## 决策

1. **仅客户端 + 原版交互**：所有容器读取与移动都走原版协议：`MultiPlayerGameMode.useItemOn` 打开方块容器，`handleContainerInput` 发送容器点击，`handlePlaceRecipe` 让服务端把配方材料放进工作台。不新增网络包，不需要服务端安装本模组。
2. **不显示原版界面**：两个客户端 Mixin 接管后台会话——`MenuScreens.create` 在 HEAD 取消并自行创建菜单挂到 `player.containerMenu`；`ClientPacketListener.handleContainerContent` 通知内容同步；`handleContainerClose` 在 HEAD 取消，避免原版关闭我们的终端界面。
3. **扫描模型**：在玩家交互距离内枚举方块实体中实现 `net.minecraft.world.Container` 的容器（箱子/木桶/潜影盒/漏斗/熔炉/发射器/投掷器/酿造台/合成器/书架/模组容器），按距离排序逐个后台打开、等待同步、快照容器槽位（菜单槽位数 - 36）、关闭。双箱只扫描一个半块并去重。
4. **拿取**：按快照里目标物品所在容器逐个打开；整组用 `QUICK_MOVE`（Shift 点击），零散数量用 `PICKUP` 拾起 → 右键放入 1 个 → `PICKUP` 放回剩余。每 tick 最多 8 次点击，点击后等待 5 tick 让服务端确认，再回读槽位计算实际移动数量并更新快照。若打开后物品已不在（快照过期）则跳过该容器；若实际移动为 0 且确实有物品，则判定背包满/不可拿取并结束。
5. **合成**：门控条件为 `FabricLoader.isModLoaded("quickshulker")` 且扫描范围内存在 `Blocks.CRAFTING_TABLE`。配方来源为客户端配方书（`ClientRecipeBook.getCollections()` → `RecipeDisplayEntry`，仅取有序/无序工作台配方，`craftingRequirements()` 提供材料）。流程：用贪心匹配把材料从容器拿进背包 → 打开最近的工作台 → `handlePlaceRecipe(containerId, recipeDisplayId, useMax)` → 等待 → 对结果槽（槽 0）`QUICK_MOVE` 取成品，最多重复 20 次。
6. **界面**：`TerminalScreen extends Screen`，覆写 26.1.2 的 `extractRenderState(GuiGraphicsExtractor, ...)`；自绘面板/网格/滚动条/按钮，搜索框用 `EditBox`；物品图标与数量用 `gg.item` 与 `gg.text`，悬浮提示用 `gg.setTooltipForNextFrame(font, stack, x, y)`。界面布局参考 Storage Terminal，悬浮预览参考 QuickShulker，均为独立实现。
7. **依赖**：只有 Fabric Loader + Fabric API；`quickshulker` 仅为 `suggests` 软检测，不参与编译与运行链接。

## 备选方案与取舍

| 方案 | 结论 | 原因 |
|---|---|---|
| 服务端模组 + 自定义网络包 | 未采用 | 需要服务端安装，无法用于原版/别人的服务器；与"客户端模组"目标冲突 |
| 直接读取客户端 `BlockEntity` 内容 | 不可行 | 未打开的容器内容不会同步到客户端（潜影盒等） |
| 依赖 QuickShulker / Storage Terminal 的 API | 未采用 | 前者没有公开 API 且许可证为 CC-BY-NC-4.0；后者为 All Rights Reserved；用户也明确"界面参考，不是依赖" |
| 用 2x2 背包合成格代替工作台 | 未采用 | 只能做 2x2 配方；用户要求"附近有工作台可以合成" |

## 风险与已知限制

- Mixin 依赖 26.1.2 的 `MenuScreens.create`、`handleContainerContent`、`handleContainerClose` 签名；MC 版本升级时需复核。
- 受保护区域/反作弊可能拒绝容器交互，此时会话超时（1.5s）后跳过该容器。
- 合成页只显示配方书同步到客户端的配方；未解锁配方可能不显示（取决于服务端同步内容）。
- 打开/关闭容器时其他玩家仍能看到箱盖动画和声音（原版行为）。
