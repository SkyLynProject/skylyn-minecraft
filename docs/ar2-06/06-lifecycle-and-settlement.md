# 实际运行路径及职责

## 1. Actor 身份与控制权
`RecoveryRecord.Identity` 保存原有 sponsor/group/dimension/profile/home/anchor 及 radius（24—96），`RecoveryNbt` identity schema v2，兼容 v1 默认24。此前恢复总以24格范围限制，丢失自定义范围。本轮保留原始半径并检查同组身份一致性。并非自动扩大授权。

`SettlementSession.grant/resume` 仍由实际存活实体、原玩家明确恢复手势、原作用域与宿主条件建立新的 Worker、generation、authority epoch。旧恢复记录不是授权。日志 REGISTER 包含新代次，ACTOR_CONTROL_LOST 标出失效代次。`live/beforeTick` 保留实际 entity UUID 与 native object 一致性检查、作用域、lease 等；新增乘坐状态不支持独立自治时保守停权（当前 Minecraft adapter 一律不接管 passenger，未实现 RM-007 通用多席位控制拓扑）。脱离后不自动恢复旧任务，需新有效授权。

`respawn` 保留原工程实验性 keep-inventory 复活规则，不将它解释为普遍原生 Minecraft 公平性机制。原授权失效、旧任务结算后，同一实体仅在原实验策略内重新 grant，保留原期限、输出新旧 generation、真实 inventory/equipment 一致性。研究 CX0/CX4/CX5 与乘坐状态不再走此自动复活路径；真实死亡与恢复仍未验证。

## 2. 生命周期结算
`SettlementSession.revoke` 首先从活动 workers 移除并设 revoked/autonomous=false，记录实际控制失效；不让后续代码把旧 Worker 当成有效授权。活动 execution 输出中断证据，L3 MissionIntent 使用精确 lease 反馈 INTERRUPTED，随后 closeMission 终止使命、取消异步建议、释放当前设施 lease 和资源 claim，并停止移动、采矿、拾取、生产、战斗等原有实例。旧任务与组织历史分离，不删除已取得真实世界成果。旧生命、复活、撤权、关服原因分别记录。未全面覆盖所有外部 Mod 回调、原生事务及工具故障边界。

`FacilityCommitment` 保留 Task ID 及历史结果，成员释放导致 PAUSED，而不是删除稳定 Task。最后成员离开时 `WarehouseLedger.releaseAllForDormancy` 释放开放依赖及短期领取权并保留数量历史，归档后允许重建 group。尚有其他有效成员时保留当前合法任务依赖，继续沿用 AR2-04 接续机制。稳定 Task 不因成员死亡或退出自动重新发令。普通遗留 Mission 的历史仍为原有有限运行记录，非全部持久化 Task。未知 cargo checkpoint 不被一般 autosave、成功行动或新 grant 静默清空；单个实体 checkpoint 仍非完整事件日志，新的未知事件可替代旧记录。

## 3. 不确定结果及对账
`FacilityCommitment.restore` 读取稳定 ID、site、state、历史 effect，剥离 actor/mission 附件。ACTIVE 快照转换为 UNCERTAIN；PAUSED/WAITING 可作为重新规划候选；ACCEPTED/REVOKED 历史保留；不恢复旧执行 lease。`WarehouseLedger.restoreHistory` 保存请求、实际曾入库/领取数量及状态，OPEN 转为 RECOVERY_REVIEW，无 snapshot/claim/hold 被恢复，不能把历史 deposited/received 当当前库存。原有 `recoverFacility` 对箱子和空闲炉进行 marker/真实容器/授权检查，仓库重新读实际库存，非空炉保留现有内容，不自动补偿。

`markTableUncertain` 将实际工作台原生未决效果接入组织历史与地点 fence；归档当前未决任务及恢复时的 ACTIVE 快照，重启构造 `recoveryFences`，已迁移设施建设路径检查该 fence。此机制不是所有原生修改的全局位置锁：旧采矿、临时支撑及外部 Mod 不具备持久化 fence，不能据此宣称全世界事务隔离。

`reconcileTable` 为原 sponsor 的显式新决定：当前已重新授权 Actor、同维度、实际可见与交互范围、合法土地、无活动 table mission、无其他组未决 fence。若 UNCERTAIN 且实际空气，保留旧任务为 REVOKED、过去效果仍 unknown，解除该组 fence，再由现行政策建立新任务；不补发物品、不重播旧操作。若旧 ACCEPTED 且真实表仍在，由 sponsor 显式授权当前工作台，记录历史身份未证明，不自动认领同外观设施。若未知位置非空，拒绝并保留隔离。旧 ACCEPTED 位置实际观察为空时可记录损失并保留过去成果；不能证明仍存在的方块就是当年方块。

本轮未实现通用原生因果回执、临时支撑跨重启清理、任意非空未决设施自动认领、全部 Mission/Intent 历史持久化、通用外部工具 panic、载具多控制拓扑。对应 TASK-01/02/03/04/05、AUTH-04、ACTOR-06、EFFECT-01/02、RES-03 的证据为有限 C0/C1，非完整认证。
