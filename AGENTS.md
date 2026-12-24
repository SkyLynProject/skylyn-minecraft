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

## 当前研发基线：AR4-14D（2026-12-24）
- 固定 SkyLyn 主仓库修订 `0a44fc14dfa63895e2c2a3e9413716a9b8d2d416`，主仓库位置由工作区提供；先读其 Skill 0.5.0 / QUICK-REFERENCE、适用原始规范与 DR-002，再追踪实际宿主写入。
- 当前跨项目共享登记入口为主仓库 `sharing/`（SHARING v1.1）；上文旧 reference/sharing 路径仅历史记录，不另建贡献库。未授权不得修改主仓库。
- 当前实机综合验收统一固定 16 Actor，目标 AR4-14J。旧 1/4/8/16 差分实机方案仅为历史；保留单模块离线回归。
- 14D 采用与验证详情见 `docs/ar4-14d/README.md`；后续不得把 Core 模拟报告为宿主真实结果。

## AR4-14E 增量
- 纯知识模块入口 `MinecraftKnowledge` / `L0ModuleRegistry`，不取代既有 CapabilityRegistry 原生执行绑定。新增专业能力优先复用现有工具及明确语义，不赋予任务、资源或世界写权。
- `STARTUP` 为编译期不可变注册表；Publication 为独立 scoped 更新门候选，不得冒充已经接入 Host 规则热更新。原生时效、权限、规则及效果沿用实际 Host 核验。
- 采用及验证回执 `docs/ar4-14e/README.md`。下一轮 AR4-14F，标准实机节点仍为 AR4-14J 固定 16 Actor。

## AR4-14F 增量
- 林业 `ForestryWorkJournal` 接入旧宿主的真实回执，SettlementSession 仍为唯一实际执行协调者。不得将 journal 回收量当作第二份库存或任务信用，也不得并行启用 ProjectControlPlane.submitAction。
- `COMPLETED` 仅为有界观察树干采集片段完成，不代表整棵树、入库或完整战略任务。跨任务/磁盘恢复和完整宿主构建仍待解决。
- 采用、验证与14G前置差额见 `docs/ar4-14f/README.md`。标准实机仍为 AR4-14J 固定16 Actor。

## AR4-14G 增量
- ForestryWorkJournal.attach 只允许已知且新鲜匹配目标的有界再认领；旧 binding 不得恢复为执行权限。实际任务及原生写权仍由 SettlementSession 旧链负责。
- WarehouseLedger 是实际仓储预留唯一账本；稳定设施需求可在真实有效的人员交接空窗接受实际供给，领取仍须重新绑定。RelayReservations 按端点排他，Host 容量2，保留合法在途任务。
- 采用、验证、差额详见 `docs/ar4-14g/README.md`。下一轮 AR4-14H；固定16 Actor 的综合实机节点仍为 AR4-14J。

## AR4-14H 增量
- `StrategicStockAdvisor` 是纯 L0 计算工具；预测货物不等于实际库存。`StrategicContinuity` 是 L1 本轮选择的局部政策，retention 不是任务分派或执行权限，禁止将其加入新准入 portfolio。
- `RelayReservations` 仍为实际运输预约唯一所有者；动态 admissionLimit 仅限制新增分配，不撤销有效 lease。本轮实验采用最大2、每8名 live member 一个名额向上取整的政策。
- 采用、验证和差额详见 `docs/ar4-14h/README.md`。14I 优先整合与验证，14J 综合实机固定16 Actor；未通过 Host 构建门不得宣称可运行。

## AR4-14I 增量
- 原任务证据归属和当前执行授权分离；在 finish/revoke 清除原生句柄前结算可核对回执，禁止借此恢复旧权限或向新任务重复记功。
- 运行时 alpha.15，实际 build gate 已不再要求已删除的 ProjectActionPermit；归档构建输入使用 deterministic SHA256，不伪造 Git 历史。
- 标准实机仅固定16，见 `docs/ar4-14i/FIELD-GATE-16.md`；未通过实际 Host build/JAR 门不安排实机。采用、验证、遗留详见同目录 README.md。

## AR4-14J 候选
- 当前运行时 alpha.16；原生完整构建与16 Actor实机尚未通过，参阅 docs/ar4-14j/LOCAL-FIELD-GUIDE.md。不得将离线测试或手动日志就绪当作综合自治通过。
- 累计补丁基于最初 AR4-14C 快照，须处理删除清单；不自动覆盖未知本地修改。

## S01 · 基础组织稳定
- 维护者已提供并授权读取的新主仓 pin：`61f4eaf045023c7ba4a8f39ee6c8198c401d282d`，`SkyLyn-repo-0.12.2-2026-12-24.zip` SHA256 `24e604e00df05ce307722658ea84de9e5bf03bac495770e055d3e012104b4397`，Skill 0.12.2。实际工作区路径由维护者/环境提供，不假定 ../skylyn 是当前已审核版本。先读其 AGENTS.md、Skill/QUICK-REFERENCE、相关原文与真实 Host 调用。新 pin 取代本项目旧研发 pin（历史记录保留）。
- 当前运行时 S01-A / alpha.17；S01验收目标及固定16人、用户只在F集中实机的约定见 docs/s01/PLAN.zh.md。A回执见 A-README.zh.md；不把 Core 反例修复当成宿主能力恢复。
- 研究依据和证据边界：主仓未经授权不改；认知/求解用于实际行为，保留有效简单方法；不新增强制统一求解器、审批链或将验收阈值写成运行控制规则。

## S01-B
- 当前版本 S01-B / alpha.18；实际原生拾取接近及部分回收的连续性修订，见 docs/s01/B-README.zh.md。
- 本地 NeoForge 专服证据及 agent 追溯入口：docs/s01/SERVER-TRACE.zh.md。只对授权的独立测试目录进行实机验证，继续固定16、F集中实机，不把离线验证当实际效果。

## S01-C
- 当前源码候选 S01-C / alpha.19；矿业入口/返回几何、原生矿石开采、实际工具支持和升级/余量策略见 docs/s01/C-README.zh.md。沿用S01-B回收及A组织修复；不改变现有Host授权。
- 本机专服Agent追溯入口 docs/s01/SERVER-TRACE.zh.md；实际Host构建仍BLOCKED，固定16人的最终综合实机验收在F。阶段补丁以最终S01-F累计交付，不要求逐轮合并。

## S01-D
- 当前源码候选 S01-D / alpha.20；实际探索采样、有限缓存中的新发现、合法前沿及定向观察者站位衔接见 docs/s01/D-README.zh.md；认知成果和物资产出分开。保留 DR-010 研究候选地位，不增加统一探索许可或调度。
- 继续使用 docs/s01/SERVER-TRACE.zh.md；完整Host构建BLOCKED，固定16人的最终综合实机及累计补丁在F。

## S01-E
- 当前候选 S01-E / alpha.21。保留原有效设施链，改善已承诺站位、非工作台未建场地恢复、配送任务内库存复查和小型工作棚几何。详见 docs/s01/E-README.zh.md。
- 新旧14J实机记录是历史问题/保留能力基线，不是S01效果；本地专服构建与固定16 FULL/24000ticks集中验收仍在F，S01累计补丁在F统一交付。

## S01-F
- 当前集成候选 S01-F / alpha.22；A～E实际行为保持，新增同窗只读诊断与本地Agent交接。docs/s01/F-AGENT-PROMPT.zh.md 是此次授权的合并、构建、专服测试、归档及定性入口。
- S01-F综合实机仅固定16 FULL、24000 measured ticks；实际Host构建BLOCKED，实机UNTESTED。历史日志用于问题和保留能力基线，不作确定版本因果结论。不得改变用户生产服或原始档案。累计补丁以14J为基线，识别A～E中间快照，未知改动先三方合并。

## S01-G
- 当前运行时 S01-G / alpha.23。固定种子19970823与真实世界出生点、16 FULL/24000 measured ticks；G-AGENT-PROMPT.zh.md 覆盖F旧种子/出生点与复活统计口径。
- 饥饿保留2HP；实际食物回血；正常安全复活保留物资，不扩大原授权。继续追查闲置与矿业保护，保存F失败证据。Host build BLOCKED，G实机UNTESTED。主仓冻结规范未修改。
