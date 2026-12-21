# 01a–01d：源码证据、契约与当前准入

## 1. 宿主真实机制
工程 NeoForge 21.1.200（ModDev 2.0.107），参考 .251 sources / userdev；先前实际 .252。输入哈希见 `../ar2-00/baseline.json`。没有精确 .200 完整生成源码和 Gradle 依赖；以下调用链证据限参考 .251，不能据此认证 .200/.252 等价。

- `net/neoforged/neoforge/common/CommonHooks.java:594–670`：物品使用过程通过 `captureBlockSnapshots` 捕获，调用原生 useOn，取得方块快照，在单方块场景调用 EventHooks.onBlockPlace。事件取消则恢复快照和旧物品状态；允许则提交新物品状态、onPlace 和 markAndNotifyBlock。
- `net/neoforged/neoforge/event/EventHooks.java:186–201`：EntityPlaceEvent 使用实际实体、快照及支撑方向，返回取消状态。
- `net/neoforged/neoforge/common/util/BlockSnapshot.java:69–79,150–185`：旧状态捕获、restore(flags)；实际结果需核验。
- UserDev `patches/net/minecraft/world/level/Level.java.patch:16–57`：捕获时推迟通知；`patches/net/minecraft/world/level/chunk/LevelChunk.java.patch:25–26`：捕获时不运行普通 onPlace。
- `ServerPlayerGameMode.java.patch:18,38,109`：玩家交互还涉及其他准入。SkyLyn Actor 不是 Player，禁止冒充 FakePlayer、虚构原生玩家操作能力。因此本轮只提供明确限制的 `Actor EntityPlaceEvent` 单工作台操作，**不是玩家右键放置的完整等价物，也未证明所有保护 Mod 兼容**。

旧 `SettlementSession.build` 是先扣料再直接 setBlock，本轮仅共享 table 走新 `TablePlacementPort`；现有检查、组织登记仍在其原责任方。源码路径 `H/` 和 `C/` 同 AR2-00。以符号定位（代码行号随提交改变）：
- `C/PlacementInteraction.java`：无 Minecraft 类型的版本化契约、owner-thread 准入门、受限执行 journal、效果观察、归因与隔离。
- `H/TablePlacementPort.java`：绑定真实 Actor、目标和授权查询；Host 原生交互、快照捕获、事件、回滚/物资确认，实际效果读取。无战略、分工和目的选择。
- `H/SettlementSession.java::tableScope/placeTableThroughPort/build/advance`：在真实 `FACILITY/table` 分支调用，不建立并行自治控制。`Worker` 每次注册拥有独立 generation 与 epoch；`SettlementSession` 拥有会话 ID。仍使用既有 `SettlementCommitments.Mission` 与 `WorkDirector.Ledger.Task`（局部租约），不假装已经拥有 v2.0 的长期 Task/Intent；此切片 operation id 绑定一次执行租约。实际旧 sponsor 未记录时报告 unknown，不虚构操作者。
- `H/SkyLynMod.java`：版本标记更新；保留原有控制路径。显式旧 `place_table` 仍使用 StationBackend，与新路径区分；玩家/管理员接管仍可改变世界，端口不拥有全局排他世界锁。

## 2. 端口语义（非统一 SDK / 非冻结 ABI）
Profile：contract=0.1.0，adapter=minecraft-actor-table/0.1.0；实际 NeoForge ModList 版本作为 Host/规则标识的一部分（unknown 时不声明机制），只支持 `place.single_block` 的 plain crafting_table → crafting_table；普通 air，已加载、可见、距眼≤3格、实体不占用、支撑方块稳定、现有土地/物资/组织授权。未声明任意 BlockItem、玩家右键、特殊组件、复合方块、挖掘、通用移动或 MOD 自定义放置能力。动态完整规则更新协议后续实现。
Scope：session, world, actor, generation, authorityEpoch, sponsor（可未知）, mission ref, intent/lease ref。Observation：受该授权绑定的单点、真实块、对应普通物品计数、host tick。Proposal：operation, version/rules, before observation, desired block。当前实现为同步 owner-thread 小操作，tick 是时效域；完整库存副本和支撑状态在 native adapter 复核，未使用全世界版本。没有阻塞等待推理或新增线程。宿主原生监听器耗时与异常无法由本端口保证，尚无实测开销。
Receipt：NOT_ADMITTED/ADMITTED（端口准入，不等于原生准入），NativeStatus NOT_SUBMITTED/REJECTED/APPLIED/UNKNOWN，Effect NOT_OBSERVED/NO_CHANGE/CONFIRMED/UNKNOWN，Attribution NONE/EXACT_OPERATION/UNKNOWN。NO_CHANGE 仅指已核对的目标与实际库存，不表示任意 Mod 的所有世界副作用均被撤销。EXACT_OPERATION 限当前受限同步链中的已核验目标及精确库存变化，不宣称跨所有事件的全局因果。
原生步骤：在有效 actor/mission/role/plan/land/reach 和实际库存条件下，捕获原有状态，暂时 setBlock 并推迟原生通知；调用真实 Actor EntityPlaceEvent；若取消/权限或状态变化，只恢复本操作可明确识别的原始目标快照，正常拒绝不扣料；若仍有效且目标/支撑/全库存复验通过，提交实际库存减少1，再完成原生通知，随后独立读取实际块及库存。核心 gate 还核对版本、身份、提交前观察和效果增量。任何不确定结果不自动补偿物资、不重试、不冒充成功。回滚异常、额外快照、原生回调改变目标、通知后效果变化都可形成 UNKNOWN，现场必须检验；不能保证一般 Mod 事务原子性。
已确认效果与 L2 接受独立：`tableScope` 再复验，才进入旧 board.confirm 并记录 `HOST_PLACE_REGISTERED`。如果回调期间撤权，旧 Worker 不再 finish 或登记；真实已发生效果保留在 receipt，不视作新授权。单点已确认不等于长期设施可用性验证。受限的实际效果核对不是撤权后新增规划读取。

## 3. 不确定效果与局限
- session 内 submitted 集合按 operation id 去重（4096 上限；满则拒绝，不淘汰已提交记录而复活操作）。未知效果按 world+site 隔离；同一会话的自主 build 在该点拒绝，包括新租约；其他地点仍可运行。上限为实验参数。尚无自动人工/组织对账解除接口，无跨重启持久化；不能承诺 exactly-once 或崩溃原子性。旧操作路径和用户直接修改仍可改变世界。AR2-06 持久化之前不得据此声称 REC-01。
- 原生快照流程非完整玩家事件链；精确 .200 API 编译、.252 兼容、第三方监听器撤销/修改、异常及回滚必须实机验证。对于多个意外快照，尽可能仅恢复明确归属的目标；其余副作用/目标归因未知，不自动重放或宣称恢复完整世界。不能将所有异常都判为无变化。
- 原有设施规划中 traffic/baseAccess 冲突、候选生成、持续意图、无任务问题未解决；若无法到达 build 分支，不能从缺少 receipt 推定端口失败。AR2-02 解决 Task/Mission/Intent 和 CX0 控制初始条件。
- 未修改其他机制的原生准入；不新增泛化协议、消息总线或工作脚本。没有新增原料或工具注入。

## 4. 对应 v2.0
主要提供 INT-01 / AUTH-02,03,04 / EFFECT-01,02 / EXEC-03 / ASYNC-02 的首个局部工程证据。版本、权限与效果分离可供 C1 检验；C2 必须真实 Host。对完整不变量而言保持未认证状态。ACTOR-02、TASK-04、RES-05、KNOW-07/08/09 等仍有原 AR2-00 缺口；不以本次端口抽象替代它们。
