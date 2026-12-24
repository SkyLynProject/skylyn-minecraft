# AR4-14G — 资源池与工程协作（交接与资源服务候选）

状态：CORE PASS；HOST JAVA SYNTAX PASS（无符号解析）；HOST BUILD BLOCKED（无本地 Gradle 发行版）；HOST FIELD UNTESTED。
下一轮 AR4-14H。综合实机节点保持 AR4-14J，固定 16 Actor，不增加 1/4/8 差分实机。

## 来源与采用
- Minecraft 输入 `skylyn-minecraft-ar4-14f.zip` SHA256 `5b93bdcfa5c1702dc12a246ca45f45f0decb2b3998d5a98b3fff58d0722999a8`，无 .git。
- 主仓库 HEAD `0a44fc14dfa63895e2c2a3e9413716a9b8d2d416`；输入归档 SHA256 `dabea7afa49c638739e80f39feb5a3a0e41aa2ff490c8335eb89b7336e26ceed`。
- 查阅 14F 实现回执、Skill QUICK-REFERENCE、DR-001、DR-002。关联 ORG-03/04/05/09，DR2-A05/P04/P05，RM-018/020/022 方向。继承前轮固定采用版本；无主仓库修改、新外部依赖、虚构 Git 提交或共享成果发布。
- L2 使用现有 SettlementCommitments、MissionIntent、TaskLedger、WarehouseLedger、FacilityCommitment、HaulTicket 及 Host 原生执行；不另造真实资源账本。14F ForestryWorkJournal 仍是工程效果视图，不是原生执行权所有者。

## 1. 持久林业工程再认领
原缺陷：每个旧任务结束后留下孤立项目存根，新任务即使接手同一棵已观察的树干也新建项目，无法继承实际产出与剩余掉落物。
- ForestryWorkJournal retained 持有项目历史；remember 保存已观察的未移除格、world-qualified site、BlockState 指纹；nextBySite 只索引暂停项目的最低已知剩余目标。
- attach 接受现有 Host 已有当前任务/mission，依据同组、同 item、确切 site、fresh 同状态指纹、1200 ticks 交接窗、唯一候选、PAUSED 且没有未知效果判定，重新分配新的 grant 与计划；项目 ID、已确认的树干移除、已回收量、原生回执去重、剩余掉落量、清理义务均保留。
- 旧 binding 无效；同一活动项目或多个/冲突/变化/过时/未知候选不得重复投影。完成的旧项目不阻止新的已授权工作。新的工程须由原调度任务触发，不主动抢占人员。
- SettlementSession 在开始及第一次实际到达目标前接入，要求实际可见且状态匹配；原有任务合法性和 target claims 不被替换。在重新绑定时，只针对原 UUID 的已知掉落物，重新核对实际 ItemEntity、物品、组件、保护范围、拾取权与当前 claim，再加入原有 ResourceRecovery。按真实回执结算，不能从旧记录复制物品或复用旧授权。
- 完成条件要求本地树干观测闭合并无之前的已知未移除格，继续沿用 14F 输出与清理验收。未知树枝、已观察不到的顶部不自动推定完整。
- 边界：匹配的是最新可见格/状态，不是持续方块实例身份；不证明物理世界没有发生同状态替换。只有已观察的剩余目标可再认领，不推测相邻隐蔽树干；没有已知剩余目标、旧债务或未知效果仍需专门对账。附着被拒不授予或撤销原有 native lease，旧合法工作可继续但无新工程投影，日志 FORESTRY_PROJECT_ATTACH_DEFERRED。尚无新调度器主动找回暂停工程，无跨服务器磁盘恢复、迟到效果完整对账或跨任务支援方块清理执行。历史索引/扫描和回执保留需14I容量治理。

## 2. 暂时空缺的设施工程仍可接受资源
原缺陷：稳定 WarehouseLedger.Dependency 虽然在旧 mission detach 时保留已存入的货物，但 donorNeed / deposit 要求当前有 requester；人员交接空窗阻断继续供给。
- WarehouseLedger 新增带 taskLive predicate 的 donorNeed / deposit，仍使用同一 existing dependency 和同一独占数量账本，保留旧 API 的有接收人约束。
- SettlementSession.stableDependencyLive 核对实际 table FacilityCommitment 的 durable task ID、有效组织目标和 profile。若当前无 worker，仅允许 WAITING/PAUSED 且 dependency 未绑定 mission；有 worker 则仍校验原接收者身份、当前 mission/intent。实际 donor 在 transfer 前继续通过原 processLive、胸箱身份/可达/容量/保护/源目标双边库存核验。
- hasDepositDemand 直接查询现有 demand，不构造虚假的 requester 或 mission。匹配先过滤合法 task 再按 expiry/ID 选择，减少失效需求遮蔽合法候选。
- deposit 只有双边确认等量实际库存变化才保护对应数量；有效 effect ID 一次性消耗，即使没有增加保留量，避免随后重放利用新库存。原有 reserveFor/admission/confirm 与 detach/attach 保留，旧 worker 的领取授权不会转移给新人。
- 资源供给不等于设施建造完成；仍由原 FacilityCommitment 的真实 placement receipt 验收。当前跨工程例子仅是已有工作台持久任务供给；不声称已完成所有矿业、林业和建筑项目之间的因果物资追踪。一般库存是可替代资源，不能凭物品种类把任意仓储存入归给某个林业项目。

## 3. 按冲突域分配运输资源池
原缺陷：RelayReservations 全组单锁，任意已运行运输会挡住其他仓储；同时 planGroup 隐去已锁仓库的新建议，可能让当前运输目标自身从 portfolio 消失。
- 原 RelayReservations 改为同一个 pool 内多个 Lease；每 Actor 同时一个，source/destination 两端都排他，最大容量可配置 1–16；兼容默认1，NeoForge Group 显式设为2。仅提供可行候选，不强派两个人；保留原 REBALANCE 按 category 的 mission 限制。
- RelayOffers 使用 available 判断当前 Actor 和具体仓库端点。实际 reserve 与原 WarehouseLedger 源库存 claim 连续取得，失败释放当次 endpoint lease。失效、过期、释放仅影响相应 lease，其他端点独立继续。源库存、真实双边数量、玩家交互、可达性、当前任务、原始 ticket 均继续校验。
- planGroup 对仍有合法 lease 和 RESERVED/IN_TRANSIT haul 的有效 mission 保留其原有目标，避免锁导致新 offer 消失后错误撤销已存在运输。只有真正的端点/权限/使命变化或到期才移除；不绕开 profile、task 或 native 检查。实际运行中的 relayLive 改用 processLive，核对现有 task/intent owner。
- HaulTicket 保持运输中货物真实存在于背包、到达目标才记录实际送达；中止后的 CARGO_HELD 不伪造入库/退货，未知不自动重放。
- 本轮容量2及交接窗1200是局部工程试验参数，非冻结架构约束；尚未实现动态通用人员/工具/设施资源池、嵌套池、容量策略自动调整或跨任务 cargo 自动移交。14H需考虑政策表达，14I需实际性能和冲突回归。

## 4. 实际宿主变更与证据
Host 修改 SettlementSession.java：beginForestryJournal、closeForestryJournal、stableDonorNeed、stableDependencyLive、hasDepositDemand、transfer、relayOffers、relayLive、planGroup。
Core 修改 ForestryWorkJournal、WarehouseLedger、RelayReservations。没有修改现有原生库存写入实现，没有添加新的命令/执行入口，保留 0.4.0-alpha.14 运行时版本以兼容既有日志与构建工具。
新增 FORESTRY_PROJECT_REATTACHED、FORESTRY_PROJECT_ATTACH_DEFERRED、RELAY_GOAL_RETAINED 等诊断。没有完成 Host 编译、运行验证或新增性能证据。

## 5. 实际验证
- `javac 21.0.12.1`；javac --release 17 编译 364 Core 文件。
- Java smoke 172/172 PASS；新 ForestryHandoffSmoke 与 OrganizationResourcePoolSmoke。
- ForestryHandoffSmoke：16 Actor 身份，原项目/成果/债务延续、旧 grant 拒绝、具体坐标与状态验证、过期和未知拒绝、其他独立成员继续。
- OrganizationResourcePoolSmoke：16 Actor 身份，设施交接空窗真实形状的 deposit、保留量隔离、新成员实际形状 withdrawal、重复效果拒绝；两组独立运输、端点冲突和容量、cargo held、不相关任务继续、数量守恒。均为 Core fixture，非原生实机。
- 原 OrganizationDependencySmoke、RelayIntegrationSmoke 及所有既有测试通过。旧测试中的小规模模块回归保留，不是要求用户做差分实机。
- Python 139/139 PASS（启动时无关 spreadsheet warmup 警告，退出码0）。
- NeoForge 43 个文件 JavacTask.parse，0 syntax errors。没有 SDK 符号/类型检查。无系统 Gradle 或本地 wrapper distribution；未重试可能下载依赖的 wrapper。无 JAR、无实机。
- 所有验证记录见 VALIDATION.txt。

## 6. 下一轮与遗留门
14H：L1 战略与政策，利用现有真实设施、仓储、运输和工程事实；避免新平行控制器。优先落实需求与容量政策、目标连续性、真实产出及阻塞，不把活动率当产量。
14I：需补齐14F/G差额、唯一权责及原生效果链审计、资源池容量与历史记录预算、完整 Host 构建、16 Actor 综合回归证据。14J 若未满足交付门，不强行宣称可实机。
上游研究候选：交接空窗期间持久任务可继续接受真实资源；端点冲突与组织并发容量分离；在途工作不能因锁导致候选消失而失效。证据限于离线及代码路径审计；尚未正式登记。
