# 实际能力机制与职责

## 1. 源码依据与迁移

保留已有 `CapabilityRegistry`（注册/发现/同步原生 Binding 准入）、`ApproachAdvisor`（几何范围）、`VerticalAccessAdvisor`（有限支撑列）、`MoveSession`（实际导航、句柄、到达结果）、`TravelMemory`（实走路线）、`TemporarySupportSession`（跳跃、落地、下降及回收）。没有复制 Baritone 或 Mineflayer 源码。参考机制及版本见 `../ar2-00/00b-host-mechanisms.md`；原生快照依据见 `../ar2-01/01-native-and-contract.md`。参考 .251 与编译 .200 差异仍待验证。

旧 `TemporarySupportSession.preview` 明确允许泥土、圆石、木板和原木，按材料排序并只扣除固定1件非泥土储备；并非随机选择任意物品，但实际能消耗生产材料。旧 `place` 先扣库存再直接 setBlock。本轮替换这些路径，而非仅新增不可达的建议类。

## 2. L0：有限候选、可发现和可描述

- `core/.../CapabilityRegistry.java::AdviceModule/AdviceCatalog` 为纯建议提供者，构造时注册、查询时按机制发现；未知 ID 返回 Optional.empty，已支持但没有候选返回空列表。复用原 Descriptor 语义；不把异步移动的提交当作原 `Binding.execute` 的已确认效果。现有原生注册接口原样保留。
- `core/.../ReachAdvisor.java` 实际注册五种机制：`reach.exact_stand`、`reach.interaction_station`、`reach.recorded_leg`、`reach.local_progress`、`reach.support_base`。候选包含 station/target、几何距离估计、是否最终交互站位候选及需要核对的条件。没有提供万能跳跃、架桥或未知 Mod 机制。Descriptor 的产物是 *candidate*，不是已经到达的事实。
- 查询范围：交互站位由原 ApproachAdvisor 有限几何范围返回；支撑基地沿用原 VerticalAccessAdvisor 的最多24个几何基地；历史走廊由调用者提供前5个路段；本地进展查询由原108个邻近样本组成，通用证据输入限128。返回该给定范围内所有符合提供者语义的不同候选，不在 L0 选最终行为。旧 VerticalAccessAdvisor 内部24个基地排序上限仍在，未满足任意全局搜索的完整性。单个 provider 可返回多个候选，尚无墙钟硬 deadline 或异步查询版本协议（AR2-07）；不宣称 KNOW-07/08 全部符合。
- `core/.../SupportMaterialAdvisor.java` 从一个已检查的几何列及真实可用材料预算生成所有支持的候选，给出缺料量、实际扣减上限、需要移除的临时块数、相对成本。只支持普通 `minecraft:dirt` 与 `minecraft:cobblestone`；圆石需要正确回收工具。材料不足不被解释成地形不可达，几何候选空也不能证明真实世界无路。成本（泥土每块1、圆石每块4）只是实验排序单位，不是实际时间、经济价值或原生保证。

## 3. L3/L4 真实路径

`host/.../SettlementSession.java::approach` 现在通过注册式 L0 查询选择交互站位、支撑基地、已走过路线与局部进展。实际站位、视线、边界、占用、native MoveSession 支持范围仍逐项准入。L4 保留已有阶段化查询：先尝试直接站位，再考虑已授权支撑基地、历史路段、有限邻近进展；每次未必查询全部机制，不声称全局最优。局部进展由 L4 按距目标排序；历史路线仍使用连续可见前缀。保留每任务/目标尝试次数约束。

`startMove/movementResult` 同一实际 MoveSession 用于精确站位与接近路点。保留 movementProcess 身份，增加预期站位；原生返回 ARRIVED 后，实际 Actor 必须仍然在对应站位且落地，才向调用者报告 ARRIVED。动物/战斗接近和紧急退避的原专项 native 接口不伪装成固定站位；其他 legacy 直接移动入口不宣称迁移。普通接近实际复用于采集、工作台/熔炉合成、设施建设、耕地/种植/收获、仓库检查/存取及援助/转运等原有调用者。目标达到交互距离后仍由原行动入口分别检查实际交互前置条件和权限。

`supportAuthorized` 仅保留已有采集使命明确限定的垫脚执行：当前有效 Mission 和执行 lease、实际采集动作、非 CX0、非援助依赖、非矿场工程。地形修改不是普通 Reach 请求天然拥有的权限。未增加建设、农业、物流的垫脚授权。`supportLand` 继续检查真实土地范围、保护、基地通行、农田、实际设施、排他资源，并额外排除计划设施及矿场工程。未来将临时地形修改变成显式通用 Intent 约束，而不是进一步扩张这个遗留范围。

`REACH_CANDIDATE` 仅是提交移动请求，不算到达；`REACH_BLOCKED` / `REACH_SUPPORT_BLOCKED` 向现有任务反馈有限证据内没有合法方案、几何方案不足或材料短缺。没有增加固定角色或改变 L1 战略。
