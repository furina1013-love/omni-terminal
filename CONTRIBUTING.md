# 贡献指南

- 提交信息遵循 [Conventional Commits](https://www.conventionalcommits.org/zh-hans/v1.0.0/)：`feat:` / `fix:` / `docs:` / `chore:` 等。
- 新功能先开 Issue 或在 PR 描述中写清动机、做法、验证方式。
- 提交前本地运行 `./gradlew build`；CI 全绿是合并前提。
- 不提交密钥、构建产物（`build/`、`.gradle/`）与 IDE 配置。
- 引入外部代码须登记到 `THIRD_PARTY_NOTICES.md` 并保留许可证。
