# 贡献指南

## 开发与集成

- 从 `dev` 创建任务分支，例如 `feat/new-building-rule` 或 `fix/npc-commute`。提交使用 Conventional Commits，每项提交聚焦一项变更。
- 向 `dev` 发起 PR。通过本地验证和 Forge CI 后再评审合入。PR 说明变更目的、主要改动、实际验证、游戏验收范围，以及配置、依赖和存档的兼容性影响。使用 Agent 参与时注明。
- 使用 Java 17 和 Forge 47.4.4。先在仓库根目录运行 `mise install`。本地和 CI 使用同一个 Gradle Wrapper。

| 命令 | 用途 |
| --- | --- |
| `mise run check` | 执行 Gradle 检查和 JUnit，也是主线 CI 的入口 |
| `mise run test` | 单独执行 JUnit，可传入 Gradle 的 `--tests` 参数 |
| `mise run build` | 检查并打包模组 |
| `mise run client` | 启动开发客户端 |
| `mise run server` | 启动开发服务端 |

兼容性测试使用隔离存档。涉及城市模拟时，核对入住、岗位、库存和保存恢复。个人 JDK 覆盖放在 Git 忽略的 `mise.local.toml`。提交前排除密钥、个人数据、世界、缓存、日志与临时构建产物。

## 发布

1. 获准发布后，在 `dev` 核对 `gradle.properties` 的 `mod_version`、变更说明和游戏验收结果，将 `dev` squash 合入 `main`，再用普通合并把更新后的 `main` 同步回 `dev`。
2. 为 `main` 上通过 CI 的提交创建带注释的 `v<mod_version>` 标签。推送标签会触发 [Forge Release 工作流](.github/workflows/release.yml)，校验标签与版本，重新构建并上传 JAR 和 SHA-256 校验文件。
3. 只验证标签时，可从 `main` 手动运行该工作流，填入现有标签并保留 `publish=false`。结果可从 Actions 的 `forge-release` 构建产物下载。补发已推送的标签时才选 `publish=true`。工作流保留现有 Release。

工作流发布 GitHub Release。游戏服部署与客户端验收按独立流程进行。
