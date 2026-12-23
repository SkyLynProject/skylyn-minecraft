# AR2-00d — 职责、状态所有权与迁移边界

## 1. 主路径及旧入口
基线 70a2da0；H/、C/ 路径见 00c。H/SkyLynMod.java:80–104 创建并 tick 所有 Session。实际 spawn_survival 主路径为 SettlementSession；旧研究入口仍在 H/SkyLynMod.java:118–527，包括 mine_grant、auto_enable、goal_move、team_move、move、mine、produce、craft_table、place_table、stone_age、melee 等。仅因类存在不能认定活动；同一个 Actor 的新旧命令仲裁需 C1/C2 专测。

主路径：ServerTickEvent.Post → settlement.beforeTick / maintenance.beforeMovement → MoveSession / PickupSession / MiningSession / ProductionSession / 其他旧 Session → SettlementSession.tick → observe / planGroup / choose / selectMission / commitBest / advance / finish / observeMission。H/SettlementSession.java:432–541,708–769,1008–1130,1635–1690,1691–2064,2742–2800,2801–3215。
不引入第二套长期并行自治控制；首场景实验必须在明确的新旧隔离配置下运行。

## 2. 状态所有权及写入审查
| 状态 | 现有真实持有/写入路径 | 迁移后的逻辑责任 |
|---|---|---|
| 世界/实体/物品栏 | Host；H/SettlementSession.java:3216–3279 等直接操作；H/ActorInventory.java | Host 权威，Adapter 只传递合法事实/准入/执行/效果 |
| 规则与配方 | H/ProductionSession.java:13–50；C/RecipeNeedAdvisor.java | L0 一致版本、完整候选、截止 |
| 战略政策 | Group.goals；H/SettlementSession.java:1008–1130 | L1 持续意图、固定/委托/禁止条件、验收、版本 |
| 组织承诺 | C/SettlementCommitments.java:34–58；H/SettlementSession.java:1608–1623 | L2 独立 Task 存根、效果/剩余义务，不随 Mission 清除 |
| Mission | C/SettlementCommitments.java:31–58；H/SettlementSession.java:1635–1690,1931–2064 | L2 授权唯一活动 Mission；L3 局部执行视图 |
| 共享情报 | Group.resources/seeds/water/observedMap 等，H/SettlementSession.java:49–100,708–769,1272–1300 | L2 接收证据/合并，合法查询，时态与未知明确；L0 分析不写正式事实 |
| 排他与库存 | C/WarehouseLedger、LocalTargetClaims、SharedFacilityBoard、MaterialDemandBoard | L2 真实预约、共享可用条件与消耗资源分开，执行前复验 |
| 设施与空间 | C/FacilitySitePlan、ProductionDistricts；H/SettlementSession.java:2372–2441 | L2 规划承诺，交通仅参考；永久受阻按固定/委托条件上报或重规划 |
| 局部持续意图 | C/LocalProductionPlan；H/SettlementSession.java:1435–1451,1931–1974 | L3 目标条件、证据、选中候选、未满足依赖、切换代价 |
| 执行过程 | C/CapabilityProcess；Move/Mining/Pickup/TemporarySupportSession；H/SettlementSession.java:2801–3215 | L4 实际机制过程、局部执行选择、类型化效果；无战略/组织写权 |
| 授权 | H/MiningAuthority、HumanProtection、SettlementSession.java:342–356,419–443；C/IntentRuntime.java:23–52 | 玩家/Host 权威；L1/L2 缩小委托，L3/L4 不能自行扩张；当前准入独立 |
| 历史/恢复 | C/WorldMemory、RecoveryRecord；H/MemoryCheckpoint、RecoveryNbt | L2 组织存根持久化，L0 合法知识缓存，Host 当前核验；无旧命令重放 |
| 队列/异步 | H/SkyLynMod.java:80–104; H/ProductionSession.java:39–50; H/MoveSession.java:443–501 | Runtime 有界传递、消息身份、版本、期限和背压，不拥有 Task |

这是首批主要写入路径，不是全字段访问图。组/成员的所有未迁移专项字段及所有 legacy 入口实际权限等价性留在后续对应纵向迁移审查中。未以类名或物理进程推断职责。

## 3. 已有组件：保留、迁移、替换
| 策略 | 实际组件 | 理由与条件 |
|---|---|---|
| 保留、增加边界验证 | MoveSession、MiningSession、PickupSession、CraftBackend、NativeHeat、StorageExecution | 已有原生执行和核验；仅在确认原生准入/未知效果后包装，不能把 setBlock 等直接视为完整合法 |
| 保留机制 | TemporarySupportSession、VerticalAccessAdvisor | 几何/上升/下降/回收可复用；后续便宜材料获取及通用到达，不能将专用采集入口当通用能力 |
| 复用改造 | CapabilityRegistry、Knowledge、RecipeNeedAdvisor、ConditionSolver、DependencySolver、CapabilitySequence | 已有语义和求解；改造候选完整性、期限、更新状态、版本及查询可解释性 |
| 优先复用并对照 | CommitmentLedger、DecisionRegister、IntentRuntime、CapabilityProcess | 旧路径已有契约；实际 MaintenanceSession/MiningExecution/ProductionSession/ObservationExecution 使用过 IntentRuntime；不能声称 SettlementSession 主路径已统一。检查代次、存根、执行权释放及效果对账后再接入 |
| 迁移 | SettlementCommitments、LocalProductionPlan、WorkDirector | 有效排他及配方路径保留；组织 Task 与局部 lease 分离；局部计划终点必须是使命实际效果 |
| 迁移 | ObservedWorldMap、ExpeditionHints、WorldMemory、TravelMemory | 保留观察数据结构；正式写入、合法 scope、时态及查询由 L2 负责 |
| 迁移 | WarehouseLedger、SharedFacilityBoard、MaterialDemandBoard、FacilitySitePlan、ProductionDistricts | 保留预约与空间算法；Task 稳定承诺、跨任务效果关系及释放独立 |
| 渐进替换 | SettlementSession.choose / commitBest / planGroup 中混合责任 | 按纵向场景替换实际调用，不复制一套全能中央控制器；可共址，按语义而非类/目录拆分 |
| 暂不迁移 | 尚未覆盖的农业、矿场、战斗、玩家援助及旧命令 | 保留旧代码且标记非新契约覆盖；只有在真实回归通过后移除旧路径 |

## 4. 风险与优先次序
P0：原生准入/实际效果、当前授权/代次、唯一控制路径、Task 存根与持续意图。P1：L0 候选完整性、硬截止、规则更新、共享情报/协作、任务效果关系、临时支撑。P2：数据复制/队列和 IO 开销、全量计算、经验/跨宿主、全面玩法迁移。优先次序是本次工程选择，不改变冻结 MUST，不意味着未到阶段可违反规则。

具体同步风险：H/HumanProtection.java:38–46 在 touch 中打开 FileChannel 写盘；H/SettlementSession.java:1008–1130 遍历成员和库存并组合目标；H/SettlementSession.java:1240–1270 逐目标/线索路径搜索；H/ProductionSession.java:22–38 规则目录捕获。没有现场 profiler 不能判定哪项是最大瓶颈。已存在 4 线程有界队列（64）、主线程调度和性能日志，应先保留并测量。

## 5. 尚需设计澄清/工程申报
- 现有 Actor 自定义死亡恢复/饥饿究竟属于宿主公开非对称能力还是需要改成标准配置；现阶段明确为 Research 非标准条件，不能作为标准公平优势。
- 精确建设坐标来自玩家/L1 时不得改变；来自 L2 受托选址时仅可在原委托中重规划，具体允许条件需在场景契约明示。
- 临时地形修改不是移动授权的自然延伸。普通到达未显式授权泥土开挖/垫脚时必须报告缺口，不能消耗共享生产资源或破坏人类设施。
- 21.1.200 原生放置实际调用链及 Actor 适用事件语义待验证；如宿主没有相应控制入口，返回不支持，不伪造玩家或宿主能力。

这些是工程申报、风险及后续确认项；不修改 v2.0 核心权责。
