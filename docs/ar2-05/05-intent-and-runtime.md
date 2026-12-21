# 实际职责与契约

## 源码依据及职责
- `core/.../MissionIntent.java`: 每个当前 Mission 的 L3 持续身份；Constraint 分为 OPEN / EXACT，禁止动作及附带效果与目标形式正交。Relation 表达目标、合法依赖或无关行为。单个当前执行绑定，条件记录及反馈。调用方必须证明依赖关系和真实权限；该类不创造任务、不推导宿主规则、不自行授权。条件列表最多32，单意图执行身份最多128，达到上限拒绝新的绑定；非规范硬性参数。
- `core/.../FacilityIntent.java`: 保留已有工作台特化条件 ACQUIRE_ITEM / REACH_AND_PLACE，同时复用 MissionIntent 的唯一 ID 与精确目标，不创建第二个实际意图。原 AR2-01 placement Scope、Task/Mission/Intent/lease 字段及 wire contract 不改。
- `host/.../SettlementSession.java::initializeIntent/selectMission/grantCx4/grantCx0/closeMission`: L2 分配当前 Mission 后，L3 建立对应持续 Intent。普通使命采用 OPEN，工作台 EXACT；CX5 显式禁止 ROAD/LIGHT/HAUL 与临时地形支撑，CX0/CX4 保留原限制。其他旧场景没有被自动授予新权力。原任务策略、当前授权、候选范围及宿主检查仍适用。历史组织任务不因 L3 意图关闭而删除。
- `allowed/initial/intentAllows/intentRelation/intentTarget`: 候选首先保持现有任务语义；精确工作台建设及目标旅行对应真实固定 site，合法获取依赖可以使用不同位置。禁止动作过滤与精确位置准入不替代原 L0/host 检查。普通 OPEN 使命尚未完整迁移成可配置的任意效果约束；仅临时支撑增加实际附带效果约束检查。
- `refreshTableIntent/ruleOffers/commitBest`: 当前真实库存维护 held 条件，既有 L2 确认进度维护 mission_credit；根据已重新验证的当前配方下一步或缺料建议更新 recipe_input 命名空间。旧材料条件从当前条件集合移除，不把已消耗中间物继续标记成任务未完成。条件本身仅为有限认知；不能作为执行授权或任务验收。已有工作台实际持有时停止为该使命制造新工作台，合法失去时重新打开获取条件。
- `LocalProductionPlan` 保留原 L0 revalidate + 实际消耗/产出核验。旧代码在 revalidate 失败时可能保留 stale suffix 与旧库存保护；本轮失败时清除。`commitBest` 对工作台获取阶段和装备目标，若有当前已重新验证且可准入的计划后缀下一步，优先该步骤，不再仅由局部候选评分替代它；其他使命的既有选择规则保留。中断/失败清除旧局部计划，原生真实物品状态不回滚。
- `commitBest` 原先在关闭过时使命后可能仍使用本次生成的旧候选，尤其 heat-collect 路径拥有优先入口。现在使命关闭后退出本次决策，重新生成后续候选；熔炼领取必须仍对应 READY 实际批次、当前任务、成员、位置和物品，过滤失效候选。未完成的原生炉内物品仍真实存在，不能假设自动返还。
- `beforeTick/advance/processLive`: 在 pickup/mining/production 等 native tick 前检查 L3 的执行绑定、原 mission、当前目标/委托策略与原执行 ledger。活动操作必须持有当前唯一有效执行身份。L4 仍负责实际原生准入和效果，不能自己改任务。此 gate 扩大了原来只核对 mission ID 的前置检查范围，可能在目标组合快速变化时导致更多暂停，需要真实回归检验；不是性能提升声明。
- `finish/observeMission`: OBSERVED、BLOCKED、INTERRUPTED、UNKNOWN 独立反馈；只有绑定的租约可反馈一次，过期/旧租约不能推进新意图。UNKNOWN 进入 UNCERTAIN，不自动重放；原异常回收及撤权策略保留。反馈是行动级结果，不是整个任务完成。L2 仍根据原宿主实际效果和承诺验收决定任务完成；只有 L2 已接受才关闭为 SATISFIED。独立站立安全行为不取得新的 Mission。当前实现仍依赖 legacy 宿主各能力自身同步核验；不代表所有 native call 已有严格统一回执。
- `choose/commitBest/closeMission`: 复用现有 IdleWorkAdvisor/missionBudget/goalCooldown/assistance 机制。L3 记录当前阻塞原因，已有 L2 释放策略结算旧使命、保留组织 Task/实际已得成果，再从当前授权组合选择合法后备；不执行两项独立使命。关闭使命取消旧配方 future、清除关联建议与计划。异步全局代次及硬截止见 AR2-07。

## 约束与风险
OPEN/EXACT 与禁止行为属于可组合工程表示，不是独立三类控制器。当前仅工作台真正使用精确 site + 生产阶段；普通使命的 credit 条件是通用进度表示，不是通用因果条件网络。当前禁止行为由宿主场景传入，尚无完整玩家任务语言和所有副作用分类。现有 L2/L3 高耦合仍在 SettlementSession 内，本轮未机械拆分文件。128 lease/32 条件、CX5 2400 tick 为主动选定实验边界。未测 CPU、真实延迟、实际生产吞吐。对应 ACTOR-02/04/05、TASK-02/03/05、EXEC-01/03、INT-01 只提供有限 C0/C1 证据，不宣称完整符合。
