# S01-K · 局部求解与有证据的任务替代 / alpha.27

## 基线与目标
- 直接基线：S01-J 完整源码归档 SHA256 `0cc44514090d80ff16906f468b2e88da700997ff9aff9f012a1dc1c04025678a`。保留 H 生存/自然水农业、I 在途货物和直接材料使用、J 矿业安全及真实回收链。
- 研究证据：S01-G 历史 field.zip SHA256 `a195c7dcdfd7114930a4b2a9746ba9fc228bed26a54131de5508031da20a4e54`，server.log SHA256 `828e269043609881a20c1d812db1aae473485762d96a0e2f94645fa956d76`。G 实机构建身份差额见 H。H/I/J/K 暂无新实机。
- 主仓 pin 沿用 `61f4eaf045023c7ba4a8f39ee6c8198c401d282d` / Skill 0.12.2。当前仅有领域源码、原任务说明和历史证据，主仓原文不能重新核验。未增加跨项目依赖，未编辑主仓、冻结规范或其他项目。
- 不追求让 Actor 看起来在动。工作必须有现行目标、合法能力、实际局部事实与可尝试的真实执行；未确认产出不计作成果。现有 SettlementSession、SettlementCommitments、L3 process、L4 原生链仍分别承担原职责。

## G 同窗追查
使用前 24000 measured ticks（不包括末尾额外观察），原始日志回放见 K-G-ORGANIZATION-REPLAY.json。
1. 875 条 IDLE_SCOPE_DETAIL；逐条样本最多八个候选，并非唯一候选数。记录 2747 个受限 HAUL 样本、151 个非受限 HAUL 样本，HAUL 空 scope 样本 2884 个。几乎所有该类记录都有 SUPPLY:food 和 RECOVER:food，但只有 3 条有 SUPPLY:minerals，没有 SUPPLY:materials。空 scope 的仓库取出并不当然应当合法化：存在物流/生产需求才可建立其操作范围；L1 储备达到、待运、观测过期或容量占用均可能令某个 SUPPLY 目标合理缺席。
2. 385 条 release_blocked_member 均在同窗配对到同 Actor 后续首个 MISSION_ASSIGNED，363 条在 100 ticks 内配对。DELIVER:general→DELIVER:materials 73 次，反向 69 次；lighting→这两类共 77 次。125 次有两个连续显式释放且在 600 ticks 内出现 A→B→A。它们是方向切换线索，不是必然无益行为。
3. 后续使命 5 条有独立 strict effect 分类命中，124 条只有正任务信用、未命中该独立分类，253 条结束但未见正任务信用或严格分类命中，3 条没有终止记录。另有 117 个后续使命与真实仓储转移回执/Actor 库存等量反向变化严格配对，其中 4 个没有正信用或严格生产效果分类；这部分仓储工作不可误判。独立分类未覆盖仓储转移、探索增益、部分准备等，不能把 253 条直接判为真实无效果，也不能用任务信用代替生产实证。历史 G 未记录替换的具体候选，因此无法反推当时允诺的工作是否就是下一实际分派。
4. 源码直接证实：J 的 selectMission 可以依据 feasible（满足 continuation 范围）而不是 ready（满足初始条件）分出 readiness=1；另有生产/食物 profile generic survey fallback 不检查严格初始范围；assign 后 commitBest 可从非 initial 的 admitted 范围内选择首步。旧 L2 reconcile 仅有 boolean alternate，释放旧使命后下一轮重新匹配，无法确认替代的具体目标。
5. 旧资源 expeditionHints.remote 只考虑目标距成员超过六格的线索，遗漏视线近而地形阻隔、且另有新鲜已知观察站位的场景。没有证据证明每个近处目标均可回收，必须继续使用 J 的真实矿面姿态检查、实际移动和拾取核验。

## 实际实现
- **首次行动准入统一**。现有 L2 rankMission 只依据当轮 assignmentCandidate AND initial 的非空列表构造 Bid。逃生、地块操作、具体执行、定向准备、独立调查均依赖真实首步。CollectiveWorkAdvisor.admittedReadiness 让空首步无权构成 bid。保留有真实已持设施成品的合法 base-return 作为首步；取消无需目标化初始范围的 generic fallback。MissionChoice 仅是当次决策内的已排序目标与候选列表，非权威、非新任务调度器；assignMission 仍用 SettlementCommitments.assign 及既有设施 attachment，复核当前状态和 intent 后只从该 ready 列表执行；未有使命行动前继续要求 initial。候选没有观测/授权/正收益、处于冷却或被排他 claim 占用时不再挡住同范围的其他工作候选。
- **任务替代价值**。阻塞检查仍交给原 IdleWorkAdvisor，保留热处理、已绑定/实际等待物资、短期 recipe 的原等待语义。替代使用同一个 rankMission、排除当前 goal、计算假设释放后的 workload；普通配送若无真实物料请求或未被在途供给覆盖的已确认共享储备短缺，不成为释放已有使命的充分理由，仍可作为真正空闲者的普通工作。不用未经验证的通用巡游替换旧使命；有当前缺口的局部调查、合法定向准备、真实生产和明确需求配送可进入替代排序。独立调查在安全任务边界让位于实际可准入具体生产（含逃生），不因虚假候选切换。原有硬时限、单任务预算、失败/无实际进展边界保留。
- **同一决策安全交接**。旧任务已结束，先经原 closeMission 释放其租约/意图/依赖，再对选定 MissionChoice 在同一决策中进行准入复查与新使命申请；不得从另一个目标任意重选。若新条件变更后复查失败，记录 RECHECK_DENIED，保持旧权限已释放，不恢复旧 lease 或给新使命虚假成果。首次候选只可由原 L4 执行链验证；即使 ADMITTED 也不等于原生行动成功。没有跨 tick 悬挂候选或第二条控制链。
- **有目的的局部探索**。依赖性普通调查可与独立调查同轮发现，不再受 independentSurvey 布尔值的互斥范围错误影响；从现有授权 portfolio 的一个真实资源短缺（木材/矿材/粮食）或有实际农地缺口却缺种的 CULTIVATE 中寻找，优先当前使命短缺或 groupSurveyFocus；已有可执行工作则不借该目标产生无目的调查。无合适矿镐不授权以矿材供给为目的的搜索。有真实 frontier、观察站位、局部移动及 target claim 才能启动。沿用现有 surveyLimit 和 dependencySlot，只按实际在途普通调查占用移动容量，不把尚无路线的停滞 SURVEY 使命当成移动预约；使命自身 L2 concurrency 仍有效。未提高固定岗位比例。
- **接近近距离但是不可直接利用的资源**。ExpeditionHints.approachable 将近目标且距观察站位大于两格的鲜活历史观察线索纳入原有最多八条/按区域去重的候选；远目标原规则保留。缺乏已准入直接行动才尝试；优先已记录、向原观察站位推进的局部路径或真实可站点。旧路线、作用域、观察鲜度、资源重试、lead 连续性、排他权及原生导航都保留；矿物仍需正确工具，可见性/矿面/回收仍依 J。到达近站位或发现资源不产生矿物信用，observer_progress 只是诊断，不能重置生产预算。当前每个资源目标仍只保存最近一次观察站位，不保证绕障成功，远目标也可能因路径不成立而放弃。
- **回放工具**。s01_field_review.py 新增 organization 数据：记录原始行和使命 ID、释放→首个下一分派、同窗结果、有证据的短周期变化、范围样本受限/空 scope 分类、K 的替代复查状态。分开任务信用与独立效果类别，缺失/未完成记录不算失败或零产，仓储/矿业和既有营养分析保留。
- K 未改执行权、真实库存账本、共享供给算法、世界写权限、工具要求、玩家保护、主仓规范。没有增加模拟产量、脚本化岗位配比、兜底随机行动或强制调度器。

## 验证、限制与 L
- 本环境 Java 21 内置编译器以 `-source 17 -target 17` 编译 Core，非正式 `--release 17`；Host 43 文件 JavacTask.parse 仅语法。完整 Gradle 8.10.2 离线分发未缓存，构建门 BLOCKED，相关 JAR/C2/E1/Host typecheck/真实运行全部 UNTESTED。具体结果见 K-VALIDATION.txt / K-BUILD-RECEIPT.json。
- 可能的退化：收紧首步和泛用配送替代后，如果本地确无合适工作，旧目标可能等到已有预算或失效条件，不保证总活动率提高；目的化调查也会占用已有调查容量，而近站位历史线索不等于可采矿面。实际任务失效率、等待性质、重复替换、任务信用和生产实证必须在 L 同窗核验。日志 ADMITTED 仅准入不是完成。
- 下一轮 S01-L 统一采用 16 FULL、seed 19970823、世界默认出生点、radius24、独立全新生存世界、24000 measured ticks（沿已批准 G 生存条件）。先完成实际 Host build 并绑定实跑 JAR 与构建回执；实际效果证实后才谈验收。既定验收指标见 PLAN.zh.md。保留所有旧原始失败证据。执行 Agent 只执行应用、构建、运行、自动证据导出与打包，不能自行改写智能逻辑；新缺陷由研发回合继续修。无需维护者在 K 中途实机。 
