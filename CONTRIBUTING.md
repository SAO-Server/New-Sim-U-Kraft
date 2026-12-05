# 贡献指南

## 分支与发布

- 从 `dev` 创建任务分支，例如 `feat/new-building-rule` 或 `fix/npc-commute`。上游的 `main` 与 `1.20.1Forge` 是独立历史。组织分支建立前，Forge 开发以 `1.20.1Forge` 为基线。建立组织分支时保留上游历史。
- 提交使用 Conventional Commits，每项提交聚焦一项变更。通过本地检查并完成评审后，将任务 PR 合入 `dev`。
- 获准发布后，将 `dev` squash 合入 `main`，再用普通合并把更新后的 `main` 同步回 `dev`。维护者按发布范围核对版本、产物和游戏验收记录。

## 开发与验证

使用 Java 17 和 Forge 47.4.4。先在仓库根目录运行 `mise install`。下列任务使用仓库自带的 Gradle Wrapper。

| 命令 | 用途 |
| --- | --- |
| `mise run check` | 执行 Gradle 检查和 JUnit |
| `mise run test` | 单独执行 JUnit，可传入 Gradle 的 `--tests` 参数 |
| `mise run build` | 检查并打包模组 |
| `mise run client` | 启动开发客户端 |
| `mise run server` | 启动开发服务端 |

兼容性测试使用独立存档。涉及城市模拟时，核对入住、岗位、库存和保存恢复。PR 记录变更目的、主要改动、实际运行的检查、游戏验收范围，以及配置、依赖或存档的兼容性影响。使用 Agent 参与时注明。

将本地 JDK 覆盖放在 Git 忽略的 `mise.local.toml`。提交前排除密钥、个人数据、世界存档、缓存、日志与临时构建产物。
