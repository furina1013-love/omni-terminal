# Changelog

格式遵循 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)，版本号遵循 [SemVer](https://semver.org/lang/zh-CN/)。

## [Unreleased]

## [0.2.0] - 2026-12-25

### Added
- 配置文件 `config/omni-terminal.json`：界面偏移 `guiOffsetX/guiOffsetY`、网格行列数 `gridColumns/gridRows`、扫描半径上限 `scanRadius`、`showInventory`、`showCraftingTab`；每次打开终端时重新读取，改完不用重启。
- 终端底部玩家背包面板（3 行背包 + 1 行快捷栏）：左键把整组存入附近容器，右键存入 1 个，Shift+左键把背包内所有同类物品存入；优先存入已有同类物品的容器。
- 界面布局随配置自适应：面板按网格大小计算并居中，超出屏幕时自动贴边，消除按钮与提示文字重叠。

### Fixed
- 修正界面元素重叠（"重新扫描"按钮与底部提示文字重叠）及小屏/高 GUI 缩放下越界的问题。

## [0.1.0] - 2026-12-25

### Added
- 客户端按键（默认 G）打开 AE2 风格终端，后台扫描交互距离内的所有容器（含模组 `Container`）。
- 物品搜索（名称 / 注册名，多关键词）、数量显示、悬浮提示、滚轮翻页。
- 拿取：左键一组、右键一个、Shift+左键全部；通过原版容器点击执行并回读校验。
- 合成页：安装快捷潜影盒（`quickshulker`）且附近有工作台时可用，支持配方书 3x3 配方。
- 重新扫描按钮与状态显示；Esc 关闭时取消任务并关闭菜单。
