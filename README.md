# SkyLyn Minecraft

SkyLyn 项目的 Minecraft 实现与研究仓库：装载器无关的 Java 核心（`core/`）、NeoForge 1.21.1 宿主适配（`neoforge-1.21.1/`），以及配套的构建门、离线验证、实机取证与回归研究工具（`tools/`）。

> 当前候选、构建门状态、未验证范围与协作约束以 [AGENTS.md](AGENTS.md) 和 [docs/](docs/README.md) 中各阶段 README 为准。仓库保留大量历史里程碑与实机证据，**历史文档不代表当前状态**。

## 目录

| 路径 | 说明 |
| --- | --- |
| [`core/`](core/) | 装载器无关核心（Java 17），含 smoke 测试 |
| [`neoforge-1.21.1/`](neoforge-1.21.1/) | Minecraft 1.21.1 / NeoForge 21.1.200 宿主适配（JDK 21；构建细节见该目录 README 与 Gradle 配置） |
| [`tools/`](tools/) | Python 构建门、验证/审计、实机套件与回归工具；环境说明见 [`tools/README-test-env.md`](tools/README-test-env.md) |
| [`docs/`](docs/README.md) | 各阶段研发、验收与执行文档；索引见 [`docs/README.md`](docs/README.md) |
| [`evidence/`](evidence/README.md) | 实机取证归档：`field/` 原始目录与 `bundles/` 压缩包 |
| [`reference/`](reference/) | SkyLyn v1 参考规范副本与补充材料（历史参考） |
| [`AGENTS.md`](AGENTS.md) | 开发 Agent 共享入口与当前研发基线 |
| [`settings.gradle`](settings.gradle) | 根工程 Gradle 设置（`tools/build_gate.py` 会读取） |

`build/`、`neoforge-1.21.1/build/`、`neoforge-1.21.1/run/` 等为本地忽略目录，不纳入版本控制；其中可能有近期未归档的实验输出，不要当作可重建垃圾批量删除。

## 快速开始

- 核心 smoke 测试：`powershell -ExecutionPolicy Bypass -File .\tools\test-core.ps1`
- 宿主构建门：`powershell -ExecutionPolicy Bypass -File .\tools\build-host.ps1`，或 `python tools/build_gate.py --gradle wrapper --receipt build-receipt.json`（生成的根目录 `build-receipt.json` 与 `build-host.log` 已忽略）
- 实机验收前先读当前阶段执行指引，例如 S01：[`docs/s01/PLAN.zh.md`](docs/s01/PLAN.zh.md)、[`docs/s01/L-EXECUTOR.zh.md`](docs/s01/L-EXECUTOR.zh.md)。

## 历史归档

2026-12-28 结构整理：原根目录的 `M50`–`M76` 里程碑文档与早期测试记录移入 [`docs/archive/milestones/`](docs/archive/milestones/)；`s01*-field/` 实机目录与 evidence zip 移入 `evidence/`；原 README 的逐里程碑记录由本文件取代（完整内容保留在 Git 历史中）；无实现的 `forge-1.20.1/` 占位模块已移除。归档文档内提及的旧根路径按历史原文保留，当前路径以本 README 与 `docs/README.md` 为准。
