# 双基线、退化证据及研究约束

## 本轮可用基线

当前架构基线 AR2-07：完整21条 Git 提交，原有授权、稳定 Task、资源依赖、MissionIntent、配方线程门禁保留。历史 M76a 归档只列作能力基线候选，未找到与该 JAR 匹配的原始运行日志。不能将历史对话中的部分成功当成本轮独立通过。M76e debug.log 为失败样本（16 Actor，751次决策，565次 SCOUT，6次 PRODUCE；历史 JAR 与源码未建立 hash 链）。重跑分析的主要统计见 baseline-catalog.json。旧日志的 Actor IDs、登录及路径信息不复制到交付的新增文档。

新版设计仓库六份规范正文逐字节一致，REFERENCE.md 有变化；REF 汇编仍作为指导，不引入上游代码。共享入口提交 4f0cea4 与完整 REF-RG 未提供；先用 AR2-07 分支候选进行有限改进，用户本地若已有更改，应以 Git 合并而非覆盖方式采用本提交。

## 变更放大证据

SettlementSession 新增 trace-only publishPortfolio：group、previous、revision、added、removed、membership_changed、active。原目标组合保持同一赋值及决策逻辑。不是新的正式 L1 战略契约，目标属性变化也可能增加 revision。初始化时仍有原直接初值赋值，revision 从0开始。

beforeTick 活动使命失效时新增 EXECUTION_INVALIDATED，标出实际谓词：MISSION_BINDING_LOST、TASK_ABSENT/UNCERTAIN/REVOKED/ACCEPTED、PROFILE_DENIED、AID_INVALID、PORTFOLIO_REMOVED、EXECUTION_BINDING_OR_ADMISSION。最后一个为未细分旧检查，不假装明确根因。使命分派及关闭记录 group 与 revision；关闭时的 objective_status 仅为当时状态，不自动当作原因。`tools/portfolio_evidence.py` 只在同组、同 revision、明确移除的 goal 与 PORTFOLIO_REMOVED 谓词一致时建立关联；未关联事件保留。尚未做全部跨层传播或实际切换损失量化。不改变即时撤权、旧 native admission 或历史任务边界。

后续每次修复应以同一场景实际成果、行动成本、资源损耗、变更链和计算成本共同判断；禁止把动作次数少、运行 tick 多、核心测试多当成自治通过。先对照历史能力候选与当前架构基线，然后逐项复验。不得固定职业、硬编码采矿科技顺序、注入执行中资源或使用不可合法观察的矿物。建筑功能优先（真实可进入、可用设施与储存），农业的铁桶条件属于当前发展政策，不是通用游戏规则。

## 初始能力矩阵

| 能力 | 历史直接证据 | AR2-08a |
|---|---|---|
| 采集/拾取/少量合成 | M76e 日志有报告，未证明完整闭环 | C2未测 |
| 整树采集/树苗再生 | M76e 有树干支撑残留，不是成功证据 | C2未测 |
| 地下采矿/铁桶 | 无本轮匹配独立证据 | C2未测 |
| 战斗/战后恢复 | 无本轮匹配独立证据 | C2未测 |
| 探索转化为成果 | M76e 高比例探索而未形成基础发展 | C2未测 |
| 工作台、熔炉、仓库及房屋 | M76a 候选需复验；M76e 失败样本 | C2未测 |
| 铁桶后农田收获再播种 | M76e 有农业阻塞 | C2未测 |
| 4/16 Actor 持续发展 | M76e 16人失败样本 | C2未测 |

后续 AR2-08b 单 Actor 原生生产，08c 林业，08d 采矿冶金，08e 战斗，08f 功能建筑和物流，08g 农业，08h 多成员持续发展，08i 综合冻结。只有真实 Host 证据才能通过各级门禁。
