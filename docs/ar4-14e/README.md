# AR4-14E — L0 专业知识模块化（核心与宿主调用迁移候选）

状态：CORE PASS；HOST JAVA SYNTAX PASS（不含符号解析）；HOST BUILD BLOCKED（未发现本地 Gradle 发行版，未重试可能下载依赖的 wrapper）；HOST FIELD UNTESTED。
当前综合实机节点 AR4-14J，固定 16 Actor。下一轮 AR4-14F。

## 1. 来源、规范及采用
- 输入 Minecraft：`skylyn-minecraft-ar4-14d.zip` SHA256 `3ecee3283ed2b23795e3b751017ba29824d65e65be58d8e0222aeaca6f2f9e5c`。输入无 `.git`，不伪造历史。
- SkyLyn 主仓库：`0a44fc14dfa63895e2c2a3e9413716a9b8d2d416`，输入归档 SHA256 `dabea7afa49c638739e80f39feb5a3a0e41aa2ff490c8335eb89b7336e26ceed`。
- 实际查阅：主仓库 AGENTS、开发 Skill 0.5.0 / QUICK-REFERENCE、DR-002 0.2 §5、RM-023、L0-SDK、INVARIANTS；关联 DR2-D05/D07 与研究候选 M01–07，KNOW-01/02/03/04/05/06/07/08/09/10。Skill 路由 CAP-03/04、ENG-05/06/14/15；遵循前轮持续委托与效果边界。
- 独立本地实现，复用本项目现存 Java 算法；无第三方依赖或主仓库源码移植。不改冻结 v2.0、不把研究候选说成 v2.1 MUST、不修改主仓库。贡献候选尚未正式登记。

## 2. 真实旧路径及本轮选择
旧 CapabilityRegistry 同时含纯描述 AdviceCatalog 和 host-thread Binding/Grant/Attempt/execute，NutritionCapability 使用后者。RecipeNeedAdvisor 已提供基于合法捕获配方的有界搜索，CapabilityKnowledge、RecipeKnowledge、CapabilitySequence、ReachAdvisor、MiningAdvisor、ToolAdvisor 各有可复用算法。
本轮不复制第二个原生执行入口，不改 NutritionCapability、IntentRuntime、ProjectControlPlane、旧任务/资源/效果账本。新 L0ModuleRegistry 只注册可信编译期纯知识工具（不接收 Actor 或原生执行句柄）；既有 CapabilityRegistry 的执行绑定仍在原 Host 所有者线程和权限内。

## 3. 新文件与职责
- L0ModuleRegistry：namespaced ID、精确语义版本、输入/输出 Class、描述类型、单位、范围、来源、支持与限制、宿主适用性、依赖版本。构造不可变 Snapshot，拒绝重复模块/工具 ID+version、类型冲突、缺依赖、依赖循环和宿主不匹配；失败的候选不修改旧 Snapshot。允许工具版本并存、按完整 Key 显式选择；同一模块 ID 同时仅一个版本。发现返回元数据，不授予权力。泛型绑定在运行期再次检查 Java 类型。编译期信任边界，并非对恶意 provider 的沙箱。
- Publication：可选一致发布门；beginUpdate 撤下旧发布，更新期间只开放元数据诊断，不发布决策结果；publish 要求同一更新票据及宿主一致。新发布使用新 UUID（包括恢复旧 Snapshot）；结果绑定 scope、rule、observation snapshot、有效期、publication、provider、request、原输入证据、输出、耗时及状态。检查前后拒绝已变更版本/观察主体/授权代次；并发测试覆盖查询期间更新。调用方提供真实合法证据、当前 Context 和规则核验；此层只检测身份不一致，不能认证伪造证据。无共享结果缓存。
- 不对任意 provider 承诺固定时限：通用 query 收到 requiresFixedDeadline 时在执行前返回 UNSUPPORTED；未实现通用异步池或通用超时。调用者不得把不受控工具同步放入服务器 tick。现有 RecipeNeedAdvisor.bounded 仍由 AdviceRuntime 承担协作式截止、队列与原有时效校验；不声称硬实时或所有不同路径完整枚举。更新门不取消任意已运行函数，只丢弃过期结果。
- L0ObjectViews：一个 object/rules/observation 身份下提供基础挖掘计算和证据驱动分类。未知类别不阻止有根据的已知维度；影响挖掘的未知特殊效果返回 UNKNOWN 不给估算。分类未知、冲突或未提供模式标记 PARTIAL。既有 MiningAdvisor 仅是干燥、站立、无附魔模型。对规则 ID 和对象实例绑定的真实性由调用者核验，不能据已知字段推断未知机制或执行权限。
- MinecraftKnowledge：5 个模块、10 个类型化工具，复用旧算法。`STARTUP` 为不可变可信内置注册快照，热点通过一次解析的类型化句柄直接调用，避免每 tick 重复 Discover；该入口不启用动态模块更新，也不宣称已经把 Publication 接入所有 Host 规则刷新路径。现有 ProductionSession recipe capture/invalidation 保持原有规则刷新及作废逻辑。

| 模块 | 工具 |
|---|---|
| skylyn:mining | mining/estimate, mining/empty_hand_geometry, mining/tool_choice |
| skylyn:production | production/recipe_search, production/recipe_variants |
| skylyn:reach | reach/candidates（复用 ReachAdvisor 的六种候选提供器） |
| skylyn:composition | composition/verify_sequence, composition/one_step |
| skylyn:objects | objects/mining_view, objects/classification |

版本均为本轮本地工具合同 1.0.0，不是 SkyLyn SDK 或 Minecraft Mod 的发布版本。当前仅适用 minecraft:neoforge-1.21.1。规则适用由 scoped Publication 规则快照或直调者的原有原生观测核对负责；没有自动识别任意 Mod 的规则语义。
工具选择为明确返回一项的既有调用者选择投影；未声称枚举完整候选。配方搜索返回其全部原有 QueryResult、预算/已搜索根及状态，但原规划器只保留每根有限方案及选定部分路径，不代表所有理论解。配方变体返回 budget completeness；sequence 是给定顺序的资源/条件校验，非全局并行调度、资源分配或真实效果。当前对象视图仅支持所列维度，不做全局本体。

## 4. 真实调用迁移
- MiningSession：ToolAdvisor.choose 与 MiningAdvisor.estimate/emptyHandGeometry 改为 MinecraftKnowledge 的同签名入口。
- SettlementSession：两处 MiningAdvisor.estimate 与六处 ReachAdvisor.query 改为注册工具入口。
- ProductionSession：AdviceRuntime 的原有 detached bounded recipe 查询改用 MinecraftKnowledge.bounded；原库存、来源、预算（9600）、250ms 服务时间及10ms保留、线程、配方 revision、native craft gate 均未改变。
- 这些是实际 Host 源码调用点的迁移，不是仅写新的类；但未完成 Host 类型构建和实机，不能声明运行效果已经验证。新对象视图与更新门尚未接入 Host 动态运行路径。
- 不修改 L1/L2/L3/L4 决策逻辑、调度策略及权力分配；为现有调用加 typed adapter 并保留现有 native gate。保留 `0.4.0-alpha.14` 运行时版本与日志工具兼容，本轮归档/文档标识 AR4-14E。

## 5. 实际验证
- Java 21（javac --release 17）：359 个 Core 文件编译成功；168/168 smoke PASS。
- Python unittest 139/139 PASS，退出码0（启动有无关 spreadsheet warmup 警告）。
- NeoForge Java 源码：JavacTask.parse 43 个文件，0 syntax errors；未做类型/依赖解析。
- 系统无 gradle；未执行 wrapper 下载，完整 Host 编译/JAR/实机未验证。14D 的 wrapper 离线构建超时仍未解决。
- L0ModuleRegistrySmoke：重复 ID、不同语义与同形状类型、错误类型、错误宿主、缺失/不兼容/环形依赖、作用域/时态/授权代次隔离、固定时效拒绝、替换实现、候选失败、更新期间/更新竞态、旧结果失效、异常/取消。
- MinecraftKnowledgeSmoke：同一陌生对象多视图及未知相关/不相关效果；仅增加模拟规则数据即获得变体、候选缺口及实际旧算法生产链，序列库存/条件失效校验；与旧挖掘/选工具/六种站位/配方规划函数返回一致；16 个不同 observer 逐一查询及两两结果采纳隔离（256 对）。数据与观察均为离线 fixture，不是 Minecraft 新 Mod 实测。
- 未执行 Host 性能比较、规则热更新或未知机制原生效果；保留既有行为不等于证明无实机退化。详见 VALIDATION.txt。

## 6. 下一轮 AR4-14F
沿用 14D 持续委托/回执机制和本轮知识入口，先映射单一真实控制路径，再对接 Minecraft 真实观测、合法原生执行和效果。优先处理连续砍伐、树叶/局部障碍、工具、掉落物、垫脚回收及局部恢复。不要把 L0 结果直接作为任务分配、实际库存或原生动作。14G 资源池；14H 战略；14I 整合/退化门；14J 固定 16 Actor 实机验收。

## 7. 上游候选
可复用经验：同一工具的强类型语义发现和既有热路径直调可以并存；注册快照与实际权限/任务控制路径分离；多维语义按查询相关性处理未知而非按物品名整体禁用。离线证据不支持跨游戏普适性、真实 Host 性能或通用 Mod 兼容结论。后续按主仓库 sharing/ 约定登记，不在本轮擅自修改主仓库。
