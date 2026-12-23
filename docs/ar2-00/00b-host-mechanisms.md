# AR2-00b — 宿主机制与参考实现目录（首批实际路径）

范围：Minecraft 1.21.1，现有工程 21.1.200；参考 NeoForge 21.1.251 sources/userdev；不把补丁当作完整原生源码。H/、C/ 路径见 00c。以下每行是目前可定位的原生入口、实际效果、准入和差距；原生等价性均 UNTESTED。未声称全部玩法或所有 Mod 事件已调查。

| 机制 | 实际 SkyLyn 调用路径 | 主要状态与效果 / 约束 | 参考依据及待验项 |
|---|---|---|---|
| 身份/接管 | H/SkyLynMod.java:52–55,118–527,563–633; H/SettlementSession.java:395–443 | Actor UUID、会话/维度、租约、玩家、实体有效；死亡恢复非标准玩家条件 | sources `common/util/FakePlayer.java` 97；FakePlayer 非直接替换目标；控制主体与代次 |
| 合法观察 | H/SettlementSession.java:342–356,708–769; H/ObservationExecution.java | 已加载、视线、范围、时间；未观察不是不存在 | 信息 principal/scope；安全否决的邻接读取不得作为隐藏资源事实 |
| 移动 | H/MoveSession.java:190–234,407–415,443–501,507–末尾 | 观察地图、路径、碰撞、实际位置/速度；取消、临时阻塞 | userdev `PathNavigation.java.patch`；原生实体导航语义及路径更新需精确版本验证 |
| 临时支撑 | H/TemporarySupportSession.java:29–31,64–93,121–147,211–239 | 实际材料消耗、方块放置、站位、下降、回收；授权与剩余支撑 | Baritone MovementPillar / CalculationContext；Mineflayer movements；材料代价/储备、不能盲拆 |
| 破坏方块 | H/MiningSession.java:52–85,104–147; H/MiningExecution.java:16–38 | 目标身份、实际工具、速度/耐久、破坏及掉落物 | NeoForge userdev `ServerPlayerGameMode.java.patch` 18,38,69：左键、break hook、物品破坏；直接 destroyBlock 不自动证明等价 |
| 掉落与拾取 | H/PickupSession.java:30–36,108–114 | 实体 UUID、真实库存与剩余堆叠；归因与合并 | 真实实体限制、拾取延时、归属、事件与部分结果 |
| 合成 | H/ProductionSession.java:13–50; H/CraftBackend.java:37–67 | 配方、网格、消耗与产出、剩余物；版本及可用工作台 | 原生 RecipeManager/assemble/remainders；特殊配方及原生玩家交互等价待验 |
| 熔炼 | H/NativeHeat.java:62–91; C/HeatWork.java | 输入、燃料、炉中原生进度、实际取出；不可撤销在途 | 当前精确炉实体；取消后原生结果仍存在，不能盲重放 |
| 设施放置 | H/SettlementSession.java:3216–3279; H/StationBackend.java:30–32 | 计划位置、有效任务、物品扣减、实际方块；取消、部分效果 | sources `common/CommonHooks.java` 594,640；`event/EventHooks.java` 194；`event/level/BlockEvent.java` 69,98；原生放置事件/快照；首场景优先 |
| 仓储 | H/StorageExecution.java:25–30,59–67 | 容器身份、库存版本、容量、双端变化；未知事务结果 | sources `items/ItemHandlerHelper.java` 38,103；userdev `AbstractContainerMenu.java.patch` 9；原生库存机制不等于任意双端事务 |
| 农业 | H/SettlementSession.java:3568–3621 | 土地、工具、种子、作物阶段、实际收获；干地/水源 | 完整 HoeItem、作物随机 tick、loot 原生规则仍待获取准确源码 |
| 食物 | H/FoodExecution.java:11–42; H/SkyLynMod.java:613–633 | 原生食品数据、自定义 hunger/过程；拒绝未知副作用 | 非标准生存条件必须单列 |
| 实体交互及战斗 | H/CombatSession.java:86–100,256–269,321,359; H/SkyLynMod.java:73 | 目标、视线、弹药、伤害及实际效果，撤权后投射物 | LivingEntity patch、LivingDamageEvent；禁止行为契约与已接受在途效果 |
| 组织存档 | H/MemoryCheckpoint.java:9–39; C/RecoveryRecord.java:8–34 | 历史与身份，设施标记及 checkpoint；重新授权 | Host 保存与 Task 存根持久化分离；未知跨库存效果需核对 |

NeoForge JAR 内确切目录：`net/neoforged/neoforge/...`；UserDev 内 `patches/net/minecraft/...`。config.json 声明 `net.neoforged:neoform:1.21.1-20240808.144430@zip`。未提供完整生成源码，不把补丁中未出现的机制判定不存在。

## 参考实现对照（仅研究，不复制源码）
| 参考文件 | 实际机制证据 | 拟借鉴，禁止直接假定等价 |
|---|---|---|
| Baritone `MovementPillar.java:49–91` | 以地形、可攀爬、放置成本决定垂直候选 | 立体移动几何、材料和代价；Actor 不是原版玩家 |
| Baritone `CalculationContext.java:184–188` | 放置成本检查 | 接入独立权限；原参考保护占位函数不能当有效保护 |
| Baritone `AStarPathFinder.java:52–86` | 主/失败期限、取消检查、搜索边界 | deadline/预算可测；仍需证明硬截止，不照搬超时常量 |
| Baritone `PathExecutor.java:134–143,194–198` | 偏离取消、动作成本重核对 | 路径是可修正意图的一部分，不是组织任务 |
| Mineflayer `lib/movements.js:79–81,144–166` | 默认泥土/圆石，统计并选择可用支撑 | 廉价材料、实际持有与储备，缺料向上反馈 |
| Mineflayer `lib/astar.js:34–74` | 单次 tick 与总预算 | 分片与可解释部分结果 |
| Mineflayer `lib/move.js:4–9` | remainingBlocks、toBreak、toPlace、cost | 候选描述预期副作用、材料消耗；宿主准入独立 |
| Mineflayer `index.js:408–424,543–576` | 环境变化与实际材料放置过程 | 动态验证和失败反馈 |

Baritone LGPL-3.0、Mineflayer Pathfinder MIT（以输入包 LICENSE 为准）。本轮未复制第三方源码、未添加依赖；未来直接复用时另审许可证与兼容性。参考实现不是 SkyLyn 规范，也不是对 Minecraft Actor 原生准入的证明。

## 首场景原生放置待办
检查 `CommonHooks.onPlaceItemIntoWorld`、`EventHooks.onBlockPlace`、`BlockEvent.EntityPlaceEvent` 的实际调用链及事件取消后的世界/物品变化；21.1.200 精确生成源码/依赖仍缺。不能伪造玩家身份或只补发一个事件声称等价。先建立实际 Actor 支持语义、目标/影响对象、当前权限、原生返回、独立实际观察和未知效果；选择实现方法后再用 C1/C2 验证。
