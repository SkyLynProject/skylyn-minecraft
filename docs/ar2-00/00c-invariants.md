# AR2-00c — 59 项不变量 C0 工程映射

基线：70a2da0b4f631e1f6716a74cfb22258d6868ad39。规范：v2.0 根目录 INVARIANTS.md（哈希见 00a）。H/、C/ 分别为 `neoforge-1.21.1/src/main/java/skylyn/minecraft/host/` 和 `core/src/main/java/skylyn/minecraft/core/`。行号对应原始基线；未标行号时以指定文件/符号定位。debug.log 为上传的 M76e 实机记录，不能证明运行 JAR 对应 Git commit（没有 JAR 哈希）。

C0 观察分类：P=部分机制证据；G=实际结构/语义缺口；R=有证据的风险，需真实场景判定；U=未证明覆盖。不是正式 PASS/FAIL。各行 C1/C2 均 UNTESTED（未执行该项完整规范验收）；宿主构建门禁 BLOCKED。既有核心测试不自动转化为这些不变量的通过。条件性经验条款未被无依据标 N/A。正式测试必须按具体范围重新记录。

| ID | 规范 MUST | C0 | 实际源码证据 | 判断 | 后续验证 / 规范测试 ID |
|---|---|---|---|---|---|
| AUTH-01 | 玩家保有最终授权与持续接管权；AI 的权力来自明确委托。 | P | H/SkyLynMod.java:118,158–175,249–253; H/SettlementSession.java:419–431 | 召唤、撤权与租约已有入口；管理员命令与玩家主体的等价授权未全审。 | 验证玩家接管、他人命令及新会话。 C-A01 / C-L03 |
| AUTH-02 | 原生规则许可与玩家授权相互独立；提交时核对当前有效权限。 | P | H/SettlementSession.java:342–356,3216–3257 | land、reach、设施任务检查分开存在；原生事件是否完整不可由布尔检查推定。 | 用实际取消事件、权限撤销测试。 C-A01 |
| AUTH-03 | 准入检查涉及操作者及受影响资源，不能绕开宿主权限与规则。 | R | H/StorageExecution.java:59–67; H/SettlementSession.java:3262–3264 | 多资源操作有当前状态检查；直接写容器及方块的宿主准入仍需核实。 | 逐一核对受影响主体、物品及方块。 C-A02 / C-A03 / C-A04 / C-L06 |
| AUTH-04 | 撤权后不得产生新的旧授权命令；旧任务不得因迟到结果复活。 | P | H/SettlementSession.java:419–431,2662–2667; H/MoveSession.java:413–415 | 撤权清理、执行前任务检查已存在；异步及不可撤销在途效果仍需验证。 | 撤权后迟到结果、重新授权、原生在途对账。 C-A02 / C-A03 / C-A05 |
| AUTH-05 | 信息取得与共享遵守合法观察主体和范围。 | R | H/SettlementSession.java:708–769; H/SettlementSession.java:3216–3249 | 局部视线观察与共享集合并存；服务路径读取和跨成员共享缺统一 principal/scope。 | 分开安全否决与认知输入，验证信息权限传播。 C-A06 / C-R05 / C-P01 |
| LAYER-01 | 五层依据责任、权限及决定的后果划分，不依据计算量或代码结构。 | G | H/SettlementSession.java:49–100,1008–1130,1931–2064,3216–3279 | 同一对象实际混合目标组合、组织、局部选择及世界修改；未建立权责入口。 | 按真实写入权逐场景迁移，不按类数划分。 C0-M01 |
| LAYER-02 | 同一组件可以承载多项职责，但相应权限及契约仍可区分。 | P | H/SkyLynMod.java:80–104; H/NutritionCapability.java:18–66 | 共址运行和局部能力绑定是可保留实现；逻辑契约覆盖不足。 | 审查同组件多职责授权而非强拆。 C-E03 |
| KNOW-01 | L0 可供任意层直接查询；知识访问不要求沿行动委托链逐级传递。 | P | C/Knowledge.java:15–27; H/SettlementSession.java:1416–1457 | 已有直接查询与配方顾问调用；跨职责可访问性未全验。 | 以首场景记录调用者与合法范围。 C-K01 |
| KNOW-02 | L0 产生知识、估计与候选，不创建实际任务、不调配资源、不提交动作或决定最终目的。 | P | C/RecipeNeedAdvisor.java:197–253; H/SettlementSession.java:1444–1451,1931–1974 | 求解器给建议、调用者选行动；须保持无任务写权。 | 验证新注册工具不能自行分配或提交。 C-K01 / C-K02 |
| KNOW-03 | 规则事实、当前观察、推断、顾问建议与经验可以明确区分。 | P | C/Knowledge.java:6–27; C/WorldMemory.java:13; H/SettlementSession.java:1008–1034 | 知识类型、历史记忆、共享与在途库存已有区分；正式 OA 合并待建。 | 验证旧观察与预测不会覆盖当前事实。 C-A06 / C-K02 / C-K06 |
| KNOW-04 | 搜索未完成、信息不足、当前不可用、规则禁止、缺少授权必须可辨别。 | P | C/Knowledge.java:7–24; H/MoveSession.java:487–501 | 已有状态区分；实际路径失败原因和求解完整性未统一。 | 注入未知、不可行、预算耗尽及拒绝。 C-K03 |
| KNOW-05 | 能力认知以实际规则及已知语义为依据，区分潜在、当前、授权、可交付及实际效果。 | P | H/SettlementSession.java:1008–1034,2134–2179; H/NativeHeat.java:62–91 | 真实库存、在途估计、实际回收分别处理；原生能力可交付性未全审。 | 验证炉中产物、已预约物品与当前可用库存。 C-K04 / C-K05 / C-K06 / C-E03 / C-P02 |
| KNOW-06 | 未知特殊机制不主动使用；按已知受支持能力保守降级。 | P | H/MiningResources.java:1–21; H/FoodExecution.java:11–18 | 明确保守支持子集；MOD 组合机制及识别能力尚无覆盖。 | 未知机制降级、已知子能力继续。 C-K05 |
| DEC-01 | L1 给出具体目的、对象、实现方向及相关验收要求。 | P | C/SettlementPolicy.java:6–11; H/SettlementSession.java:1117–1120 | 目标含目的、对象、数量及并发；缺统一验收描述。 | 最小建设任务声明目标效果。 C-D01 |
| DEC-02 | L1 明确固定参数和委托选择范围；L2 仅在明确范围内选择或替换。 | G | C/SettlementPolicy.java:6–11; C/FacilitySitePlan.java:4–9; H/SettlementSession.java:2395–2441 | 固定条件与委托范围未在活动 Mission 统一表达；设施稳定位置没有合法改址契约。 | 精确位置与委托选址分别验证。 C-D02 / C-D03 |
| DEC-03 | 战略价值、优先级取舍、战略目的撤销属于 L1 或玩家；L2 不创造新战略目的。 | R | H/SettlementSession.java:1008–1130; C/SettlementCommitments.java:17–29 | 目标计算与组织规划共址；协助限制为现有目标，但谁有权调整政策未统一。 | L1 暂停时仅执行已授权政策。 C-D04 / C-T05 / C-R02 |
| TASK-01 | L2 维持任务身份、承诺、状态及部分成果；任务不依赖 L1 反复重新发令。 | G | C/SettlementCommitments.java:34–58; H/SettlementSession.java:1117–1120,1608–1623 | 按 Goal 分配独立 Mission；缺跨成员持续的组织 Task。 | 重复政策触发不重复承诺。 C-T01 / C-T04 / C-D05 |
| TASK-02 | 暂时受阻、单次尝试失败、任务暂停、验收完成、授权撤销不可混为一谈。 | P | C/SettlementCommitments.java:6–10,45–58; C/CapabilityProcess.java:9–39 | 区分活动、暂停、验收、撤销和过程失败；组织任务态仍不全。 | 故障注入与任务验收分离。 C-T02 / C-T03 / C-T04 |
| TASK-03 | 无法继续的未完成承诺应报告并暂停，而不是擅自删除战略目的；已取得成果保留为事实。 | G | C/SettlementCommitments.java:34–58; H/SettlementSession.java:1608–1623 | 关闭使命保留有界记录但不维护组织剩余承诺。 | 6/10 部分成果跨成员接续。 C-T02 / C-T03 / C-T05 |
| RES-01 | L2 管理排他资源的有效分派与占用；Team 的成员编排、补充、调离由 L2 负责。 | P | C/WarehouseLedger.java:19–30; C/LocalTargetClaims.java:15–29; C/SettlementCommitments.java:34–44 | 已有物资、目标、成员排他；共享可复用设施需区别可消耗资源。 | 重复预约、释放与冲突验证。 C-R01 / C-R04 / C-L04 |
| RES-02 | L2 管理资产生命周期，包括已授权的建筑出售判断；L3 可报告，L4 执行。 | U | H/SettlementSession.java:919–970,3216–3279; C/SharedFacilityBoard.java | 设施登记和失效有实现；未证明统一资产处置生命周期。 | 后续受托设施移除/替换的等价场景。 C-R02 |
| RES-03 | L2 处理实体增加、死亡、易主、转换及授权变化，更新任务与真实资源集合。 | P | H/SkyLynMod.java:52–55; H/SettlementSession.java:395–431 | 死亡恢复、撤权处理有入口；身份代次和旧承诺结算不足。 | 实际死亡、重启、玩家接管。 C-R01 / C-R03 / C-F03 / C-L06 |
| RES-04 | L2 整理合法态势与进展供 L1 查询；不得虚报资源、进度或执行结果。 | P | H/SettlementSession.java:1008–1034,1121–1126 | 共享确认库存与在途分别统计；正式对账和 L1 查询契约需补齐。 | 独立宿主快照对照。 C-R03 / C-R04 |
| ACTOR-01 | 智能归属于单个 Actor；Team 与 Task 组织协作但不让成员继承他人的能力。 | P | H/SettlementSession.java:1008–1034; H/SettlementSession.java: canMine/supports | 成员能力从实际个体工具读取；组需求不直接成为个体工具。 | 无镐成员不得使用他人镐能力。 C-L01 |
| ACTOR-02 | 每个受托管且承担自治职责的 Actor 同时仅有一个活动任务。 | P | C/SettlementCommitments.java:31–44; H/SettlementSession.java:1931–1945; H/SkyLynMod.java:83–89 | 主路径每成员一个活动使命；旧命令与各 Session 同时 tick，仍需仲裁测试。 | 同时发旧命令、新契约与紧急规避。 C-L02 |
| ACTOR-03 | 无专门任务的受托管 Actor 具有已授权的基础发展使命或适配能力的标准警戒/基本生存状态；完成后不得无故空转，也不得无授权创造战略。 | G | H/SettlementSession.java:1931–2010; C/IdleWorkAdvisor.java; debug.log | 存在长期无候选；缺政策授权下的明确合法后备语义。闲置并非一律违规。 | 验证有可行基础工作与确实无工作两种情况。 C-L03 / C-T07 |
| ACTOR-04 | L3 自主选择的局部目标、行动与队内合作服务于唯一活动任务。 | G | H/SettlementSession.java:1240–1270,1435–1451,1931–1974; debug.log | 已制造工作台仍反复寻找木材，持续意图不足。 | 持有成品后禁止无关依赖出行，除非真实条件失效。 C-L02 / C-L04 |
| ACTOR-05 | L3 可在授权及任务约束内决定包括不可逆机制在内的局部行为；跨任务协助需由 L2 编排。 | P | C/SettlementCommitments.java:17–29; H/SettlementSession.java:1635–1690 | 跨使命协助申请已有基础；局部不可逆行为与委托颗粒度尚未统一。 | 验证局部选择与跨任务协助。 C-L04 / C-L05 |
| EXEC-01 | L4 使用已知机制落实有效意图，无独立任务目的选择权。 | R | H/SettlementSession.java:2801–3215; H/MoveSession.java:507–末尾 | 执行阶段在主会话编排；移动内部有过程状态，尚无统一有效 Intent 端口。 | 隔离执行器与目标选择。 C-L05 / C-E01 / C-E03 |
| EXEC-02 | L4 遵守当前意图的风险状态；短时规避不得成为无期限目标替代。 | R | H/SettlementSession.java:1691–1710; H/CombatSession.java:86–100,321 | 安全分支、局部撤退存在；风险状态及禁止行为契约未贯穿。 | 短时撤退后恢复或明确报告。 C-E01 / C-E02 |
| EXEC-03 | L4 对受阻、拒绝、中断、过期和效果提供真实反馈。 | P | C/CapabilityProcess.java:9–39; H/SettlementSession.java:2742–2800 | 类型化过程与任务结束反馈已有；候选拒绝的原因不足。 | 无候选、原生拒绝、未知效果分别报告。 C-T04 / C-E02 / C-F01 |
| EFFECT-01 | 提案、提交、准入、实际效果与验收分别判断；验收基于合法观察及明确目标。 | P | H/SettlementSession.java:2134–2179,3257–3279; H/CraftBackend.java:50–67 | 实际库存和方块核验存在；提案、准入、效果、验收未统一记录。 | 先记录原生效果再验收。 C-F01 / C-T06 |
| EFFECT-02 | 世界目标成立与 AI 尝试的因果归因分别记录；不确定关联不得作为确定身份。 | P | H/MiningSession.java:125–147; H/SettlementSession.java:2134–2179 | 掉落物归因及库存增量核验有基础；外部玩家先完成目标需独立归因。 | 外部放置、掉落混合、未知结果。 C-F02 / C-F03 / C-R07 |
| ASYNC-01 | 高层分析与决策不得以等待完整推理为由阻塞实时运行。 | P | H/SkyLynMod.java:80–104; H/ProductionSession.java:39–50; H/MoveSession.java:487–501 | 有限线程池和完成后取结果；主线程仍存在全量计算及同步保护写盘。 | 记录 tick 尾延迟、排队及 IO。 C-S01 / C-I02 |
| ASYNC-02 | 异步结果在应用时仍满足有效身份、权限、目的与状态条件；旧结果不得复活旧工作。 | R | H/SettlementSession.java:1416–1457; C/IntentRuntime.java:23–52 | 局部规则、库存复验已有；异步建议键未含完整代次/授权身份。 | 撤权、规则更新后迟到结果。 C-A05 / C-K06 / C-S02 |
| ASYNC-03 | 观察延迟不得被解释为可以破坏宿主同步规则。 | P | H/SkyLynMod.java:83–104; C/IntentRuntime.java:3–52 | 主要原生执行在服务器 tick；异步快照安全性需逐项检查。 | 线程归属与原生事件顺序。 C-S03 / C-I02 |
| EXT-01 | 智能实现技术不得改变职责与授权契约。 | P | C/CapabilityRegistry.java:85–120; C/IntentRuntime.java:44–52 | 已有传统代码能力注册与准入，无需模型；主路径接入不完整。 | 新增机制不取得任务权。 C-X01 |
| EXT-02 | 若启用经验服务，历史经验不能覆盖当前规则、合法观察与行动授权。 | P | C/WorldMemory.java:13,113–119; H/MemoryCheckpoint.java:15–18; H/SettlementSession.java:395–431 | 历史记忆不等于跨域经验；当前历史恢复有重新授权。经验服务是否启用需明确。 | 历史线索与现实冲突；未宣称经验服务符合。 C-X02 |
| KNOW-07 | L0 返回查询范围与预算内已获得的全部有效候选，明确完整性，不以自身偏好迫选；共同规则在相同完整输入、版本及计算条件下结果一致。 | G | C/RecipeNeedAdvisor.java:217–233,248–252 | 实际多个有效部分方案比较后仅返回 best；未返回已找到全集。 | 保留合法候选全集及搜索覆盖说明。 C-K07 / C-L07 |
| KNOW-08 | 调用者指定固定时效时，期限内返回已有结果且过期不继续该次查询；未指定时效时在定义搜索范围完成或工具超时后返回，明确未探索与未知。 | G | C/RecipeNeedAdvisor.java:147,217–224; H/SettlementSession.java:1422–1429; H/ProductionSession.java:39–50 | 求解器部分支持中断，但固定调用期限/已有结果返回/不再执行尚无统一契约；tick 后取消不是硬截止证明。 | 墙钟期限、分片和取消后无工作断言。 C-K08 |
| KNOW-09 | 规则动态更新期间不发布决策相关分析结果；完整更新后才恢复，旧结果重新核对。 | G | H/ProductionSession.java:22–38 | captureSlice 更新期间 adviceView 在 manager 相同情况下仍可返回旧 catalog；缺 UPDATING 禁止发布语义。 | 规则热更新期间拒绝发布相关分析，旧结果复核。 C-K09 |
| KNOW-10 | L0 提供机制解释、共同妥协、时态推断、预算及风险分析；不改变任务、权限或实际组织事实。 | P | C/CollectiveWorkAdvisor.java; C/Knowledge.java:6–27; H/SettlementSession.java:1008–1130 | 已有覆盖、规则、估计顾问；正式账本写权与共同妥协接口需区分。 | 查询成本、风险与妥协不修改组织事实。 C-K10 |
| DEC-04 | L1 拥有独立决策触发及持续意图，基于 L2 合法过程记录；允许长期/条件/分支政策及候选外合法选择。 | G | H/SettlementSession.java:1008–1130 | 以周期性组合 Goal 为主，未见版本化持续政策及独立触发契约在主路径生效。 | 保留旧政策、L1 缺席、条件触发。 C-D05 |
| DEC-05 | L2 尊重 L1 合法可行决定；缺席或信任不足不转移战略权，超界问题报告。 | R | C/DelegationProfile.java; H/SettlementSession.java:1117–1120,1608–1623 | 模式过滤和目标结束已有；未统一处理不可协调战略与不信任主体。 | 合法指令尊重、超范围报告。 C-D06 |
| TASK-04 | L2 保留 Task 存根至 L1/玩家显式移除；执行权、预约、历史分别结算。 | G | C/SettlementCommitments.java:54–58; H/SettlementSession.java:1608–1623 | 关闭使命进入512条有界历史；主路径无独立持久组织 Task 存根。 | 关闭执行权、释放资源且保留 Task 至显式移除。 C-T06 / C-G02 |
| TASK-05 | 请求决定及任务切换预案不得阻塞其他仍有效工作；完成、撤权、失效时停止旧工作并采用合法后备。 | P | H/SettlementSession.java:1931–2010; C/IdleWorkAdvisor.java | 阻塞成员释放及热等待保留已有；组织承诺/合法后备缺口仍在。 | 等待上层决策时无关工作继续。 C-T07 |
| RES-05 | L2 管理可追溯共享情报与时态；授权主体可按需查询；事实、推算及预测严格区分。 | G | H/SettlementSession.java:49–100,708–769,1272–1300; C/ObservedWorldMap.java:15–38 | 直接改组共享集合；没有统一证据提交、合法时态查询边界。 | 旧事实、预测及未确认分别读写。 C-K10 / C-R05 |
| RES-06 | L2 基于 L0 评估在有效政策内动态委托及保护，管理跨任务协助、后备资源、终止条件及分域排他分派。 | P | C/SettlementCommitments.java:17–29; C/MaterialDemandBoard.java:26–41; C/WarehouseLedger.java:19–30 | 局部支持申请、资源承诺与期限已有；政策、后备和分域管理不完整。 | 跨任务帮助、失效预约解除。 C-R06 |
| RES-07 | L2 识别任务效果冲突与互补，依据既定优先级协调；不可同时成立的 L1 目的不擅自取舍，共享成果不重复消耗。 | R | H/SettlementSession.java:1008–1130; C/LocalTargetClaims.java:15–29 | 排他目标与共享设施有组织处理；无通用效果关系分析证据。 | 保留与消耗冲突、共享成果不重复扣减。 C-R07 |
| ACTOR-06 | Actor 自治身份以实际独立控制入口为依据；搭载保留任务记录，不人为创造控制权，消失后结算旧身份。 | U | H/SkyLynMod.java:563–614; H/SettlementSession.java:395–431 | Actor 为自定义实体，尚未核实搭载等独立控制入口。 | 如未支持则明确范围，不虚构控制端口。 C-L06 |
| ACTOR-07 | 局部冲突使用 L0 的共同优先级与妥协规则，在有效权限内避让/协调；同级先感知方通知避让，同等资源先到优先；无法解决反馈。 | P | H/MoveSession.java:190–234; C/LocalTargetClaims.java:15–29 | 已有同伴占用与排他，未证明共同妥协及先感知规则。 | 狭路相遇与共享资源竞争。 C-L07 |
| DIAG-01 | 不可协调的有效 L1 决策矛盾标为 FATAL，报告有权主体；按实际依赖隔离受影响部分，不全局无故停止。 | G | H/SettlementSession.java:1608–1623,1931–2010 | 有局部阻塞反馈；未见组织级不可协调决策诊断及依赖隔离契约。 | 局部 FATAL，其他合法任务继续。 C-D06 / C-G01 |
| REC-01 | 持久化可恢复组织记录，跨重启按当前 Host、授权、身份、规则与实际效果核对；不盲目重放或复活旧工作。 | G | C/RecoveryRecord.java:8–34; H/MemoryCheckpoint.java:15–39; C/SettlementCommitments.java:54–58 | 实体、设施和历史记忆有恢复；组织 Task 存根未持久化。 | 重新观察、核对成果、不得旧权复活。 C-G02 |
| REC-02 | 外部工具故障及外部状态变化须可隔离、报告并基于事实重建；无法核实则明确未知。 | R | H/SettlementSession.java:1422–1429; H/StorageExecution.java:59–67 | 有异常/未知结果保护，但全局隔离及多效果对账缺统一边界。 | 工具异常、玩家改动及局部恢复。 C-G03 |
| INT-01 | SkyLyn 使用明确版本的交互语义契约，适配器不取得战略/任务管理权，不伪造缺失能力；统一基础接口允许领域扩展。 | G | C/IntentRuntime.java:14–17; H/SettlementSession.java:49–100,3216–3264 | 已有旧 Host 接口原型，实际主路径直接依赖 MC 对象且无版本化统一交互。 | 首个纵向场景最小端口与真实适配。 C-I01 |
| INT-02 | 交互与计算不得阻塞宿主等待推理，交互成本有界且可测；遵守宿主同步、权限及合法部署约束。 | R | H/SkyLynMod.java:80–104; H/HumanProtection.java:38–46; H/SettlementSession.java:1008–1130 | 主线程有预算与统计，但全量计算、同步文件写入及端口成本未测。 | 单次与尾部成本、真实产出共同验收。 C-I02 |
| FAIR-01 | 默认合法人类视角与标准资源规则，允许超人类操作能力；额外信息与资源只能来自明确的宿主规则及授权。 | R | H/SkyLynMod.java:52–55,563–633; H/SettlementSession.java:708–769 | 有合法观察检查；自定义 Actor 饥饿、复活及读状态差异须列入实验配置。 | 标准人类等价条件和研究非对称配置分列。 C-P01 |
| FAIR-02 | 可识别宿主提供的非对称能力；不得为 SkyLyn 自行实现绕过规则的作弊产出或权限。 | R | H/SkyLynMod.java:52–55; H/SettlementSession.java:395–417,3262–3264 | 自定义复活需明确宿主规则及授权，不可作为标准优势；真实放置扣料尚需事件等价。 | 区分宿主公开额外能力和 AI 绕过规则。 C-P02 |
| EXT-03 | 启用经验时分别提供标准计算与经验分析，注明来源、适用性及不足；跨域复用以实际机制语义兼容为条件。 | U | C/WorldMemory.java:13,113–119; H/MemoryCheckpoint.java:15–39 | 环境历史不是已启用的通用经验分析；没有双通道或跨域复用证据。 | 暂不启用经验服务；启用时按条件性 MUST 验证。 C-X03 |
