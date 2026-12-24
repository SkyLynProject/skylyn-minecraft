# AR4-14H — L1 战略自主与组织政策（增量候选）

状态：CORE PASS；HOST JAVA SYNTAX PASS（未进行符号/类型解析）；HOST BUILD BLOCKED（本地 Gradle 发行版缺失）；HOST FIELD UNTESTED。
下一轮 AR4-14I（整合及退化治理），目标 AR4-14J 固定16 Actor 综合实机。不得因编号自动通过交付门。

## 1. 来源与采用
- Minecraft 输入 `skylyn-minecraft-ar4-14g.zip` SHA256 `754901a2263e34978c874cf4e74661545685632ba44e24e392b66495b578b68c`，无 .git。
- 主设计仓库 HEAD `0a44fc14dfa63895e2c2a3e9413716a9b8d2d416`；原始归档 SHA256 `dabea7afa49c638739e80f39feb5a3a0e41aa2ff490c8335eb89b7336e26ceed`。
- 查阅14G研发回执、实际 SettlementSession / SettlementPolicy / SettlementCommitments / MinecraftKnowledge / RelayReservations / RecipeNeedAdvisor / MissionProgressBudget，主仓库 DR-002 0.2、QUICK-REFERENCE 的 ORG-04/05/09/10、LIFE-04、AUTH-03，关联 DR2-D04/D08、P01/P01a/P02–05 及 A01/A04/A05。
- 继承冻结 v2.0 和研究候选分离，不修改主仓库，不新增外部依赖，不伪造提交或登记上游贡献。具体实验政策由本轮实现自主选择，不是冻结规范强制的阈值。

## 2. 需求、预测和实际成果分离
原缺陷：现有 portfolio 使用可转移的成员货物预测减少材料/矿物缺口；当预测刚好覆盖缺口，SUPPLY 目标消失可能撤销正在工作的既有 mission，尽管仓库还缺货。部分过期仓库观察也可能使真实需求和可计算的新采购量混淆。
- 新增纯 L0 `StrategicStockAdvisor`，输入同单位 target、confirmedFree、transferableInbound、completeObservation、creditForecast。输出实际缺口与允许新增采购的缺口，并区分 ACQUIRE / DELIVERY_PENDING / SATISFIED / INSPECT。
- 食物仍使用真实可获得共享营养，不能由预测货物抵消安全需求；木材等材料和矿物允许对已观察、可转移成员余量的预测抑制新增采购，不将预测当实际库存。过期仓库观察且已知实际量不足时标记 INSPECT，不从缺失数据推定零库存或扩张新采购；若已确认下界本身满足目标，状态可为 SATISFIED，但现有检查任务不取消。
- SettlementSession.planGroup 真实调用注册的 `MinecraftKnowledge.stockDemand`；g.foodNeed 保留实际营养缺口，g.materialNeed/mineralNeed 使用新增采购缺口；已有 portfolio 的目标生成与真实库存、原生权限不变，额外过滤不应新增采购的 SUPPLY。日志 L1_STOCK_STATE 在状态变化时给出实际缺口、采购缺口、真实 free、inbound 和观察完整性。
- 当前 confirmedFree 来源仍是既有 WarehouseLedger 的新鲜观察扣除保留量；inbound 是成员真实库存中按旧 reserve 规则估算的可转移余量，并非已承诺/已交付数量。完整性仅针对已知仓库的时效，不证明发现了所有物资。无独立库存或新记功路径。

## 3. 新任务准入与旧任务继续分离
- 新增 `StrategicContinuity.Retention`，绑定 actor + mission + goal + 可选 task UUID + reason；既有 L2 SettlementCommitments 为唯一实际使命所有者，retention 仅是当前政策许可继续的证据，绝不自行分派或恢复授权。
- 当 materials/minerals 的实际缺口仍存在、观察完整且可转移预测恰好覆盖新增采购需求时，只对已经持有当前 TaskLedger 任务、匹配 mission 和 intent 的成员保留该具体局部 task。既有合法片段可以结束并回报真实效果；task ID 变化或结束后该保留失效。后续运送仍按现有 DELIVER/RECOVER 等授权及实际供给流程处理，不给新的采集任务续签；无自动重派。
- 14G 已保留在途运输，以及旧版已支付燃料/材料的熔炉工作。原做法向共享新任务 portfolio 重新添加旧 goal，可能间接授权无关新成员。现在 planGroup 通过 owner-specific retention 保留同一实际 mission；已占用运输端点、原生 heat 状态、炉子访问、profile 等检查仍必要。
- `objectiveStatus` 先检查原有持久设施终态、profile、玩家援助有效性等硬条件，再检查当前新任务 portfolio；若缺失，仅同 actor/mission/goal/task 的 retention 可继续。运输 ticket/lease 和 heat 当前状态仍重新检查。其他原生保护、范围、实际资源、任务/意图、时间和进度预算继续由原有 Host/L2/L3 路径负责。
- 每次正常规划以实际现有成员/任务重新计算 retentions，fixture cx0 路径清空本轮保留以维持原测试语义。retention 非磁盘持久化、非第二套任务账本、非新的 L1→L4 接管路径。
- 新日志 L1_MISSION_RETAINED；兼容保留 HEAT_GOAL_RETAINED / RELAY_GOAL_RETAINED 事件名，语义现在为 owner-only 的保留转换。现有 PORTFOLIO_PUBLISHED 仍仅表示新任务准入集合变化。14I 需检查采集/分析器是否需区分保留与新增目标，不能仅从 portfolio 缺失推断撤权。

## 4. 资源池动态容量政策
- L1 本轮明确选用 `StrategicContinuity.RelayPolicy(2,8)`：最多两个运输名额，按每8名 live member 一个名额向上取整，并受当前已运行数量及端点互斥的新机会限制；允许零新增名额。16 Actor 的上限为2，并非固定岗位。该具体策略是当前 Minecraft 实验选择，不是通用 SkyLyn 默认配置，也未接入玩家可编辑政策 DSL。
- 新 L0 工具 `disjointRelays` 在 RelayAdvisor 最多8个候选内精确计算互不共享端点的最大数量，排除已经占用的端点。它是几何冲突域计数，不证明路径、货物容量、Actor 技能或类别使命都同时可执行；最终仍由既有 L2 lease + stock claim + 原生 Host 检查。
- RelayReservations 仍为原资源池唯一账本，保留物理上限和实际 leases，只新增 admissionLimit / setAdmissionLimit。缩小政策限制不能取消当前合法 leases；已有运行超过新限额时停止接纳新任务，直到自然释放。
- SettlementSession 按 profile 合法候选、实时人数和 active leases 求政策，更新同一 pool；仅在存在新增容量时发布 REBALANCE 目标，既有运输由单独的 retention 继续。仍保留每个类别的既有 mission 并发限制，不强派人员、不承诺必然两个运输。
- 新日志 L1_RELAY_POLICY。无新增原生库存写操作。

## 5. 生产瓶颈识别
- 旧 updateBottlenecks 可能把多个替代配方的工作台/熔炉分别识别成必需设施。BottleneckAdvisor.unavoidableStations 依据实际捕获的 direct recipe station compatibility，检查当前是否已有支持路线、是否有已知支持路线及去掉某设施后的替代方案。
- 仅在已知支持候选均无法绕开缺失设施时生成该设施的瓶颈依赖；当前可用/未知全体/多个可替代站点均不推定单一必需设施。已准备的实际设施物品仍由旧 preparation binding 排除。
- 需求量受原 goal.ceiling 限制。现有 facility/basic_pick 的调用覆盖不扩大为完整全产品依赖分析；只是直接配方站点兼容性，不证明物品输入齐备、全链可达或设施已成功使用。替代路线需要 L3 现有配方规划继续核验。
- L1 瓶颈优先级继续由旧 L2 idle matching 读取，不预抢占现有任务。旧食物、工具、设施、农业、照明、矿业、再造林及其他目标生成仍保留；没有固定发展阶段脚本。

## 6. L0 注册与实际接入
- MinecraftKnowledge 新增第6个模块 skylyn:organization，两个 typed 工具：organization/stock_demand、organization/disjoint_relay_opportunities，版本1.0.0；累计6模块、12工具。使用既有 STARTUP 不可变注册与直接类型绑定，未添加动态规则发布或热加载。
- Host 变更只在 SettlementSession 的 Group、planGroup、objectiveStatus、updateBottlenecks，原 L2 分派、L3 局部策略、L4 native 写路径保持不变。
- `0.4.0-alpha.14` 运行时版本继续保留，源码包及本回执标识14H。

## 7. 实际验证
- `javac 21.0.12.1`；`javac --release 17` 编译 368 Core 文件。
- Java smoke 174/174 PASS，新增 StrategicContinuitySmoke、StrategicResourcePolicySmoke，更新 MinecraftKnowledgeSmoke 注册数量断言。
- StrategicContinuitySmoke：固定16个 Actor 身份；实际与预测缺口区分、食品不使用预测、陈旧观察、预测消失时重新开放采购、真实 WarehouseLedger 拒绝使用预测库存、仅当前任务/使命/Actor 的保留有效、拒绝新 task/mission 和 profile 否决、热加工和运输保留类型隔离。
- StrategicResourcePolicySmoke：固定16个 Actor 身份；精确端点匹配反例、已占用端点排除、零新增容量和非抢占缩容、现有 HaulTicket cargo 继续、其他14个 Actor 不获新租约、重新开放容量、真实形状配方替代与未知站点识别。此为 Core 夹具，非游戏内真实组织。
- 既有14D–G离线回归保持通过。Python tools 139/139 PASS（工具环境启动时无关 spreadsheet warmup 警告，退出码0）。
- NeoForge JavacTask.parse 43 个 Java 文件通过，无 syntax errors；没有符号解析和依赖类型编译。
- 无系统 gradle 或本地 wrapper distribution；未重试可能需要下载的 wrapper。未生成 JAR，未实机，未得到组织活跃率或生产效率改善证据。

## 8. 明确差额及14I交付门
14H 是现有战略策略的增量，不是任意 L1 自由政策编排引擎。未完成通用人员/工具/设施/嵌套资源池、动态长期角色配置、任意流程 Task、完整 L1 可选直接控制；不因未实现 DSL 而宣称架构不符合。旧真实任务控制链仍是权威；ForestryWorkJournal 与14D完整工程迁移仍有差额。跨任务迟到效果、支援清理、持久化、遥测因果、记录容量及实际性能需14I治理。
14I 优先统一审计已有控制路径、明确哪些是硬约束哪些是战略调整、核验保留使命与实际回执、修复明确退化、建立16 Actor综合测试门、完整 Host 类型构建；不能以扩大 mock 覆盖替代宿主构建或真实效果。14J 必须如实报告交付门，未通过不能宣称实机候选合格。
研究候选：区分预测满足与真实满足，L1新准入与现有委托连续性分离，容量限制仅作用于新增分配。证据限于离线和代码路径审计；未登记上游。
