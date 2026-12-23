# AGENTS.md — SkyLyn-Minecraft 开发 Agent 共享入口

状态：2026-12-23。本文件只提供跨项目成果共享流程入口，不替代项目既有开发约定，
不修改冻结 v2.0 规范，不新增游戏内权限、公共 SDK 义务或与其他项目共用代码的要求。

## 权威来源

- SkyLyn 主仓库：`../skylyn/`（冻结规范与项目关联见 `AGENTS.md`、`PROJECTS.md`）。
- 跨项目协作约定（v1.0，已批准）：`../skylyn/SHARING.zh.md` / `../skylyn/SHARING.md`
  （公开地址：https://github.com/SkyLynProject/skylyn ）。
- 统一成果目录：`../skylyn-reference/sharing/`，登记格式见
  `../skylyn-reference/sharing/CONTRIBUTION-SCHEMA.md`（参考库当前仅本地存在）。

## 贡献、采用与反馈入口

- 贡献：发现有跨项目价值的成果（含失败实验与负面证据）时，在功能验收或研究里程碑前，
  按固定 commit + 相对路径或不可变归档 SHA256 登记到 `../skylyn-reference/sharing/records/`；
  未经授权不得直接改动其他仓库，可先在本地交接中给出精确修订与来源哈希。
- 采用：引入共享实现或方法时，在 `../skylyn-reference/sharing/adoptions/` 追加事件，
  记录精确修订、采用方式（直接依赖 / 移植 / 重新实现 / 只用测试）、本地 commit、
  适用差额、许可复核与本地验证结果；升级是显式依赖变更，不自动同步最新版。
- 反馈：共享缺陷、退化或撤回需求写入 `../skylyn-reference/sharing/notices/`；
  严重问题先停止不安全使用或隔离，保留旧记录，不无授权改动其他仓库。
- 许可与披露：许可未核验的源码片段及未公开交接材料不得复制、发布或传播。

## 当前边界

首个登记成果 `skylyn-reference:regression-governance@1`（RG 退化检测与治理）离线验证 PASS，
本项目真实宿主验证 UNTESTED；不要求立即采用 RG、迁移代码或运行全量测试。
