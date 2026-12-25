# Third-Party Notices

本项目为独立实现的 MIT 许可代码，**不包含**下列项目的源码或二进制，仅将其作为界面与交互思路的参考（通过阅读其公开页面、CurseForge 发布的 jar 反编译信息进行研究）：

| 项目 | 来源 | 版本 | 许可证 | 用途 | 修改 |
|---|---|---|---|---|---|
| Storage Terminal | https://www.curseforge.com/minecraft/mc-mods/storage-terminal | 1.0.3-fabric-26.1 | All Rights Reserved | 终端界面布局与"扫描附近容器"交互流程的参考 | 未复制代码，仅参考思路后重写 |
| QuickShulker（快捷潜影盒） | https://www.curseforge.com/minecraft/mc-mods/quickshulker | 1.0.2（26.1.2） | CC-BY-NC-4.0 | 悬浮预览界面的视觉参考；运行时仅通过 `FabricLoader.isModLoaded("quickshulker")` 做软检测 | 不包含其代码，也不作为依赖 |
| Fabric API / Fabric Loader / Fabric Loom | https://fabricmc.net | 0.155.5+26.1.2 / 0.20.1 / 1.17.21 | Apache-2.0 / MIT | 构建与运行依赖（由 Gradle 解析，不随仓库分发） | 无 |
| Minecraft | https://www.minecraft.net | 26.1.2 | Mojang EULA | 目标游戏 | 无 |

本项目的界面与交互逻辑为独立编写；如后续引入任何第三方源码，将在此登记并保留其许可证。
