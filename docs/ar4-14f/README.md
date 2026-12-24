# AR4-14F — 专业自治与真实宿主接入（林业纵向候选）

状态：CORE PASS；HOST JAVA SYNTAX PASS（无符号解析）；HOST BUILD BLOCKED（无本地 Gradle 发行版）；HOST FIELD UNTESTED。
14F 已提交第一条真实宿主纵向迁移：林业、清障、原生资源回收和支援方块回收。尚非完整工程控制权迁移。
综合实机验收仍锚定 AR4-14J、固定16 Actor。无需中间差分实机测试。

## 1. 来源及设计依据
- 输入 Minecraft `skylyn-minecraft-ar4-14e.zip` SHA256 `2fe032a0e62087e70770443d8729e4f7bd4c293661ea9e4a2f5c24f82261d4b4`；不含 .git。
- 主设计仓库 `0a44fc14dfa63895e2c2a3e9413716a9b8d2d416`，输入归档 SHA256 `dabea7afa49c638739e80f39feb5a3a0e41aa2ff490c8335eb89b7336e26ceed`。
- 查阅本地 AGENTS、主仓库 Skill 0.5.0、QUICK-REFERENCE、DR-002 0.2、RM-021、INVARIANTS；沿用 14D/14E 已固定采用基线。适用 AUTH-06、ORG-01/03/09、LIFE-01/02/04、EXEC-01、ENG-04/09/15、CAP-03；D01/D03/D06、A01/A04/A05/A07 研究方向。
- 本轮没有修改冻结规范、没有新增依赖、没有发布主仓库共享贡献或伪造 Git 提交。

## 2. 控制权取舍
真实路径：SkyLynMod.tick -> SettlementSession -> MoveSession / MiningSession / PickupSession / TemporarySupportSession。现有 SettlementCommitments、MissionIntent、TaskLedger、LocalTargetClaims 与 MiningAuthority 是实际任务/排他/原生准入的所有者。
14D ProjectControlPlane 的 submitAction 是新的技术准入路径，但旧宿主本身有原生异步过程及实际权限检查。直接双重启动会造成两个控制者、重复提交、清理义务分裂。本轮采用兼容的观察迁移：旧调度保持唯一命令所有者；ForestryWorkJournal 挂接项目身份、独立 worker delegation、真实回执及验收记录，不发命令、不参与任务选择或资源分配。新增 package-private observeExistingNativeEffect 是可信现有执行回执的结算入口，不是授权或再次提交入口。实际 NativeProcess 的提交未迁移到 ProjectControlPlane.submitAction，不能宣称旧控制已全部替换。
林业项目起于已存在且 processLive 的任务/mission，绑定 Actor、旧任务、mission、项目及 grant。切换局部阶段不创建第二项目或逐动作审批；结束后保存当前 Group 内的项目存根。未实现跨任务自动认领/移交、服务器重启恢复或持久化归档；同一地点被新旧任务再次选择时可能产生新的项目存根。14D 的通用恢复能力仍保留，但该宿主桥未连接磁盘恢复。
本轮不把 journal 产量写回 WarehouseLedger 或 SettlementCommitments，不产生第二份实际资源、任务信用或库存。原系统照常按原生反馈决定实际生产任务。

## 3. 实际代码
- ForestryWorkJournal：同一绑定记录已观察干活效果。原生 break process 必须目标匹配、OBSERVED、确认量1、BLOCK_REMOVED_LOOT_UNVERIFIED，且真实方块位置确认 air。清叶/清障、树干移除分开，均不给木材信用。回执 ID 去重。
- PickupSession 在 TransferEvidence 确认真正源实体扣量和背包增量后，把实体 UUID + 实际数量写进 CapabilityProcess.transfer；该句柄不因 pickup job stop 消失。林业 journal 只结算先前观察的实体和数量，超量、错误实体、错误 actor/item、重放均拒绝；支援材料回收不计木材。
- ResourceRecovery.closeSliceExact 在部分拾取时保留未完成的实体及余额；每个资源任务至多增加一次有实际拾取进展的回收尝试，仍使用旧权限、实体 claim、有限可达性、库存和实际效果检查；无新任务/跨 Actor 调度。放弃本地 retry 不表示掉落物消失；林业 journal 保留债务。
- TemporarySupportSession 记录真实放置/已核对移除坐标和 support ID，记录不确定位置及可归属的支援材料掉落实体数量。重复快照不重复增加债务，只有确认移除才解清理义务；卸载、缺失或不确定不等于清理完成。支援材料 pickup 使用已有 reserveDrop/assignBudgeted，限制精确 UUID 与数量，不以附近同类物品替代。旧材料选择、跳跃、碰撞、重力及真实库存扣量继续由原生链负责。
- MiningSession.assignScoped：普通林业破坏和既有连续采集动作在执行时额外核对同任务、当前 intent/mission、目标及安全保护；保留旧 MiningAuthority/ActionGate/native mutation 检查。失败撤掉本次授予，不复用旧授权。每次原生挖掘仍按实际工具、硬度、耐久重新选择；未改变 14E L0 工具算法。
- TreeWorkEvidence 暴露已观察移除格；发现未知树干顶部且已观察树干全部处理后，原有局部清障无法继续时，允许同任务最多两次使用原有已观察站位 approach 进行重新观察。到达后再 refreshStem/continue，不透视未知方块或自动扩大采集范围。未到达或仍无法观察，保留部分结果；未观察顶部不等于原生效果未知，不因此撤销整个人员授权。
- SettlementSession 新增 FORESTRY_PROJECT_BEGIN / FORESTRY_PROJECT_RESULT / FORESTRY_INSPECT_APPROACH / RESOURCE_RECOVERY_RETRY。保留旧 telemetry schema 和运行时版本 0.4.0-alpha.14；没有新的游戏命令。

## 4. 验收定义与限制
本轮的 COMPLETED 指有授权的**有界已观察竖直树干采集片段**，并非整棵树、所有树枝、公共仓库入库或完整生存任务。要求有确认移除、已观察顶部、至少一份实际木材回收、无已知未解决掉落物/地形义务及无标记的未知效果。否则 PAUSED，保留实际产出及存根。项目内记录量是历史回收量而非当前库存。
原生掉落来源仍依赖旧 MiningSession 的破坏前后邻近实体差分；并非逐掉落原生事件的严格因果证明，可能漏掉合并或未观察的掉落实体。扫描饱和、缺失的可归属实体、未知支援效果等标记未知，不能证明全部掉落已清理；需要真实宿主证据强化。
树干长度上限8、清障上限4、局部观察移动上限2及单次追加回收是有界试验，不是通用最优策略；未实现任意树枝/高树、游泳/水下采集、任意深矿道、重新规划完整动态多阶段工程、跨工人支援材料多类型协调。水面附近拾取仍限于已有合法可达站位；本轮无水域实机证据。支援材料分批不同种类仍可能遗留，journal 保留未完成义务而非伪造成功。
当前 Group journal 存根、事件、回执去重集合无长期容量/淘汰或磁盘策略，14I 需测量及治理。撤权时未确认的在途动作不重新提交；未在权限有效期内取得的最终回执可能无法计入该项目，需要后续迟到效果对账，不能声称完整 14D in-flight 恢复已接入。
新 journal 是证据层接入，不是已完整替换旧任务控制器。14F 的预期范围（完整林业、矿业、自治、仓储与恢复）仍有未完成部分；14G 前应补上跨任务工程生命周期/唯一所有权和真实交接机制，14I 前完成宿主类型构建与证据核对。如阻塞不能解除，不应把14J标为可实机验收。

## 5. 本轮实际验证
- JDK `javac 21.0.12.1`；`javac --release 17`：362 Core 文件编译成功。
- Java Core smoke：170/170 PASS；新增 ForestryWorkJournalSmoke、ResourceRecoveryExactSmoke。
- ForestryWorkJournalSmoke：固定16个 Actor 的独立林业项目回执；错误目标/未确认方块/重复回执拒绝；几何零木材信用；部分拾取与剩余债务；支援回收不计木材；未知/撤权暂停，其他成员继续。此为模拟输入，不是16个真实游戏 Actor。
- ResourceRecoveryExactSmoke：实际形状的逐实体部分回执、超量拒绝、余量保留、重复观察防护。
- Python tools 139/139 PASS（启动时无关 spreadsheet warmup 警告，退出0）。
- NeoForge 宿主43文件 JavacTask.parse 通过，无语法错误；无 NeoForge SDK 符号类型检查。系统 gradle 不可用、未重新运行可能下载依赖的 wrapper；14D 构建门超时差额未解决。无 JAR、无真实游戏测试、无性能结果。
- 保留 14D/14E 测试；不将离线通过等同原生正确性。

## 6. 后续计划
14F 交付林业纵向候选；14G 继续资源池/工程协作时，先解决跨任务工程再认领、保留债务、共享仓库实际交付与控制权迁移的差额，避免在证据账本之外再引入新调度器。14H 战略政策；14I 整合、构建及退化门；14J 固定16 Actor 实机综合验收。无需本轮实机测试。
上游研究候选：复用真实 Host 原有单一执行入口，以独立有界工程视图逐步迁移；真实几何、库存转移、清理义务、未知分别结算。尚未取得真实 Host 证据或跨游戏验证，未正式登记。
