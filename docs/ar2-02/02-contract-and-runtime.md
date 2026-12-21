# AR2-02 实际职责映射与状态契约

## 1. 范围与源码证据

H/、C/ 对应 AR2-00 的宿主/核心 Java 目录。全部代码定位采用稳定符号（行号随提交改变）。本轮只迁移 FACILITY/table。箱子、熔炉、农业、采矿、工具和其他旧使命继续使用原路径。

- `C/FacilityCommitment.java`: L2 稳定 Task（角色、目标、所需物品、生命周期、当前或上一次使命、已接受/未知 effect）。单个角色当前承诺，任务 ID 与 Mission ID 分离。`ensure/attach/detach/accept/observedLoss/uncertain` 表达真实生命周期。不使用旧 `SettlementCommitments.history` 512条限长历史作为 Task 存根。
- `H/SettlementSession.java::facilityTaskHistory/grant/ensureTableTask`: 以实际 group UUID 保存会话内正式 Task 账本，成员注册共享账本；即使当前组成员离开也保留会话内存根。只有现有策略提出 table 需求且 L2 已经确定位置时建立承诺。重复计划更新返回同一 ID。不是 L0 计算或某个具体行动创建 Task。
- `H/SettlementSession.java::eligibleGoal/selectMission/closeMission`: 复用原有单活动 Mission、资源预约、协助等组织能力。只有已建立、可分配的 table Task 才允许分配 table Mission。Mission 分配成功后必须 attach；失败则关闭刚创建的旧使命，不让它独立运行。释放原使命时只 detach，不删除 Task；其他成员可重新接续同一 Task，旧成员的收据不能用于新的 Mission。
- `C/FacilityIntent.java`、`H/SettlementSession.java::refreshTableIntent/tableConditionAllows/allowed/initial`: L3 持有本使命唯一的持续意图，稳定关联 Task/Mission/Intent 与明确目标位置。根据当前真实背包中的普通工作台数量更新未满足条件；没有成品时沿用既有授权配方及资源依赖，实际持有时仅接受精确目标建设和指向该目标的已核对旅行候选。通用探索、返基地（非目标绑定）、资源出行、再次合成等不再是该使命的前置行动。真实失去物品可重新打开获取条件（CX0 特殊固定初始化政策不授予生产）。正常生存/安全义务及已有原生输出回收仍按旧路径处理，不把所有行为都归因于 table Mission。
- `H/SettlementSession.java::roots/expeditionOffers/districtTripOffers/choose/finish`: 已持有工作台时不为 table 生成新的配方 root 或资源出行；清理旧局部计划和异步配方结果；目标旅行优先使用现有 observed stands/travel route，近处也可考虑能向实际目标前进的路段。每次决策及非终态实际行动结束时更新持有条件；不以消耗已放置的成品重开已接受的任务。这里仍是有限的两类条件，不是完整任意条件求解网络；获取阶段保留旧候选/局部配方计划规则，不保证任意空手场景可行。
- `H/SettlementSession.java::baseAccess/facilityScore/facilitySites/build/tableScope`: 对 L2 已经确定的工作台位置，历史 traffic>=2 不再作为独立施工否决，其他设施不改。保留基地中心、实际服务通行路径、当前方块及碰撞、农地、玩家保护、任务及土地授权、原生准入、`SettlementSpaceAdvisor.admits` 以及 `next.service` 连通性检查。不自动搬迁设施；永久受阻须反馈，仍可能阻塞。此改动对应 M76e 现场退化的一个源码缺陷，不是放宽实际保护。
- `H/SettlementSession.java::processLive/currentObjective/tableScope/placeTableThroughPort/build/observeMission`: 实际放置仍经过 AR2-01 `TablePlacementPort`，现在检查真实组织 Task 活动附件及持续 Intent。收据必须确认实际方块和库存变化，随后通过当前组织设施登记，再接受 Task。旧 Mission 只有在对应 Task 已 ACCEPTED 时获得该设施信用。成功后 Task 仍保留；之后有合法观察证明设施身份变化且原 board 失效，才允许创建新需求。其他成员不得重复建设已经确认的同一需求。
- `C/PlacementInteraction.java`: 交互契约从 0.1.0 升至 0.2.0（结构变化）。Scope 分别携带 organizationTask、mission、intent、lease；operation 与 lease 精确绑定，四种身份不得混用。仍要求 session/world/actor/generation/epoch/sponsor、版本、实际前置观察。`H/TablePlacementPort.java` 使用同一新 Scope；原生快照操作语义未改，精确 NeoForge .200 类型编译及 .251/.252 兼容性未验证。旧 `/skylyn place_table` 仍不是本场景入口。
- `H/SettlementSession.java::markTableUncertain`: 原生效果未知、已发生效果但授权变化、登记或组织验收不确定时，记录 Task UNCERTAIN；它不再接收新的 Mission。回调中已经释放的旧使命仍可报告其未决效果（同一历史绑定）；不能据此恢复权限。不自动回滚已发生的真实效果、不补偿物资、不盲重放。原端口会话内地点 fence 保留；其他旧机制/用户编辑不受该账本全局锁定。

## 2. 状态及消息语义

L1/现有 policy: 合法发展需求 → L2 以角色/目标稳定建立 Task → L2 选择已有可分配 Actor，创建旧 Mission 并绑定 Task → L3 创建本使命持续 Intent → L0 配方/位置候选（保留现有工具） → L3 按实际条件筛选合法候选 → L4 具体执行 lease → Host 当前准入/原生操作/观察 → L2 真实设施登记与 Task acceptance → 释放 Mission/lease，保留 Task。

Task 状态 WAITING / ACTIVE / PAUSED / ACCEPTED / UNCERTAIN；核心另提供 REVOKED 能力，但尚未统一全部战略/组级撤销及任务移除流程。当前政策消失时旧 Mission 暂停，Task 存根保留且不具有行动权；只有现行策略及实际计划位置一致才可能再分配。Task PAUSED 可保留上一使命的历史引用以关联回调，不表示活动授权。任务完成是历史事实；设施实际丢失后才建立新 Task，旧 Task 仍在历史中。

在单 owner-thread 内使用直接调用和不可变记录，不引入消息总线。Queue 不承担组织目的。已有异步配方查询仍保留原生命周期，持有成品时旧结果被取消/清理、后续筛选不能重新授予该任务；这不证明 KNOW-08 硬截止和动态规则更新要求。跨使命异步的完整生命周期、OA 证据合并、部分数量、多成员共同资源依赖及共享工具仍需后续迁移。

## 3. 约束与未完成项

- Task 存根仅在本次服务器会话内保留，未写入世界存档；AR2-06 才处理跨重启恢复、持久化、不确定效果对账、明确删除及代次。保留全部本切片存根可能增长内存，本轮没有实测；不按 FIFO 淘汰尚未明确移除的承诺。旧历史文件及原 RecoveryRecord 保持不变。
- 首个设施任务固定角色和实际选址；没有改址契约、任意条件图、通用任务语言或多数量/部分成果的组织级账本。现有通用 CommitmentLedger 的决策版本/恢复能力仍保留；本切片选用与活动 SettlementCommitments 兼容的窄组织扩展，不替换所有旧研究入口。
- 只纠正已经取得成品的因果前置条件，不能据此宣称空手生产、路径可达、全局闲置或共享箱子已解决。L0 仍有候选完整性/期限缺口；不增加新机制或固定配方序列。
- 原生操作受 AR2-01 限制（受限实际 Actor 实体放置，非玩家右键完整等价），原生事件/回滚/回调异常未实机验证。正式登记发生在 effect 后；若组织接受异常，保留已确认真实登记，不伪造撤销宿主效果，标记承诺未决。
- 所有新字段/接口是首个纵向工程选择，不修改 v2.0 冻结规范，也不声明整套 SDK。对应 TASK-01/03/04、ACTOR-04、EFFECT-01/02、AUTH-04、INT-01 只有本切片 C0/C1 证据；完整不变量仍未认证。未进行 E1/E2。
