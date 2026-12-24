# AR4-14I — 五层整合与退化治理

状态：CORE PASS；PYTHON PASS；HOST JAVA SYNTAX PASS；HOST BUILD BLOCKED；FIELD UNTESTED。
这是整合增量候选，不是已合格的可运行发布。下一轮 AR4-14J 的综合实机对象固定 16 Actor；本轮不要求用户做实机。

## 1. 采用基线
- 输入 `skylyn-minecraft-ar4-14h.zip` SHA256 `6df8ecbf1595fda3444751f69eb73bb6b82d33f3e41f845142b31c2faa70b3ac`。Minecraft 源码归档无 .git；不伪造 Git 历史。
- SkyLyn 主设计仓库 HEAD `0a44fc14dfa63895e2c2a3e9413716a9b8d2d416`，输入归档 SHA256 `dabea7afa49c638739e80f39feb5a3a0e41aa2ff490c8335eb89b7336e26ceed`。沿用前轮固定采用的 v2.0 与 DR-002 0.2；本轮查阅 QUICK-REFERENCE 及 14H 采用回执，关联 AUTH-01/02、ORG-01/03/09、LIFE-04、EXEC-01 和效果证据边界。主仓库未修改；既有知识源清单漂移差额并未在本轮解决。
- 实际审计入口包括 SettlementSession、MiningSession、PickupSession、TemporarySupportSession、ProjectControlPlane、ProjectLedger、ForestryWorkJournal、战略保留/资源池调用与 build_gate / playability_suite / ar4_acceptance。原宿主实际任务与原生权限所有者仍是旧的 SettlementSession 及既有执行链；不并行启用 ProjectControlPlane.submitAction。

## 2. 发现的退化风险与修复
### 2.1 原生回执与授权生命周期
- SkyLynMod.tick 中 pickup.tick / mining.tick 先于 settlement.tick。旧 `forestryLive` 要求当前授权仍有效；当任务在随后战略刷新或撤权中失效，已经发生的效果可能在 `halt` 清除句柄前没有进入工程记录。
- SettlementSession 区分 `forestryBound`（原 Actor、task、mission 的证据归属）与 `forestryLive`（仍可合法工作）。`settleForestryBeforeClose` 在 finish/revoke 时、清除原生句柄之前核对旧任务的确切回执。对于自身已绑定仍在运行的拾取，先停止该拾取，不发起新操作，再结算实际已确认部分；原生挖掘已终结时核对实际目标/air/掉落实体，未知保留不确定状态。该路径不是新的动作准入或重新授权。
- 正常回执及关停结算共享去重；记录 `FORESTRY_REMOVAL_SETTLED`、`FORESTRY_PICKUP_SETTLED`，后者包含 native_state、quantity、support、authority_current。清障/支援回收不计木材。失权后仍记得历史真实效果，但不能据此接受旧使命或自动开始新工作。未获得可验证证据的动作保持 unknown；已关闭工程之后再出现的未知效果仍待专门对账。
- 已知剩余树干位置在工作过程中更新，不再仅在 detach 时保存；原始目标也进入已知目标索引。该视图不替代 Host 实际 LocalTargetClaims 或任务所有权。依然只证明观察片段，不证明完整任意树枝/林业。
- 当前还没有跨任务支援方块自动清理、世界重启恢复、所有迟到支援/热加工/运输回执的统一持久化对账。支援观察不完整时不得视为已清理。未把该桥升级为第二个调度器。

### 2.2 准入竞争窗口
- ProjectControlPlane.submitAction 原来在 Host checks 后重新检查 plan/authority，但未核对检查期间新增或改变的有效 directives。
- 现在保留该次检查的有效约束快照，执行前核对计划和约束仍一致；变更则拒绝旧提交并等待重新准入。现有 native check/ownership 仍必须成立。此修复验证于 Core 的候选接口，未声称已经替换 NeoForge 原有 submit 路径。

### 2.3 记录容量
- ProjectControlPlane 的诊断事件改为最多4096条环形保留，`firstRetainedSequence` 使读取者可检测截断；不删除真实 ProjectLedger effects 或未结算回执来腾空间。
- ForestryWorkJournal 默认每个 Group 最多4096个项目记录，测试可配置更低。新项目达到上限时明确拒绝新增证据视图、发出 JOURNAL_CAPACITY 诊断；已有工程、待处理义务、原有合法原生任务不被自动取消。已知项目再认领仍允许。
- 这些是试验保护阈值，不是领域通用政策，不证明内存或 tick 性能已达标。项目中 per-project 历史、全局去重集合以及长期保留、磁盘归档仍未完整治理；不得把容量耗尽当正常成功。
- 14H 的真实库存/预测、新准入/既有使命保留、运输非抢占缩容保持原实现。新增集成审计覆盖部分实际日志，未完成对所有上层策略的全量因果证明。

## 3. 构建与身份治理
- 修复旧 build_gate.REQUIRED_CLASSES 仍要求已删除的 ProjectActionPermit 的错误，并核对新增工程、L0、林业、仓储、战略类。该检查是 JAR 内容身份门，不是类加载或实机执行证明。
- 为避免旧 0.4.0-alpha.14 JAR 被误作当前版本，统一 NeoForge build.gradle、mods.toml、SkyLynMod 版本/出生提示、server_research.VERSION 与 build_gate 版本匹配。本轮运行时版本提升为 `0.4.0-alpha.15`；这是自主选择的候选版本标识，并非冻结 SkyLyn 规范版本。Forge 历史后端不在本轮候选范围。
- 新 `source_fingerprint` 对选定 build/verification inputs 的相对路径与内容按长度前缀计算 SHA256；构建前后核对。源码 ZIP 没有 Git 时无需伪造 Git 提交。仍支持显式 --require-clean-source 的真实 Git 门。指纹不包括历史报告、世界和生成文件，不保证外部依赖完全可重复，也不是签名或独立可信证明。
- 离线 build_command 先核验 wrapper JAR checksum 与 Gradle 缓存，缺失时明确 BLOCKED 并停止，不冒充编译尝试成功。本次实际运行 `python tools/build_gate.py --gradle wrapper --offline --receipt ...` 返回2：Offline wrapper distribution not cached。未启动 Gradle 编译，未取得 NeoForge SDK 类型验证，没有 JAR；BUILD-RECEIPT.json 的 core/python 为 UNTESTED 是因为该次构建门提前阻断，另行执行的 Core/Python 回归记录见 VALIDATION.txt。

## 4. 固定16 Actor验收基础设施
- playability_suite 预检和 CLI 默认仅16 Actor，重复运行均固定16；原 1/4/16 等规模入口只保留显式 legacy diagnostic，用于历史资料复查，不属于新标准。默认长窗口24000 ticks。
- `ar4_acceptance` 的 AR4-14J-16 模式要求所有计划项固定16、至少24000 ticks、实际 rebuild、前后 build input 指纹一致、JAR SHA256 一致、完整 runtime window、实际 state/effect 及组织采样证据，并检查新集成审计；不把证据就绪自动等同自治、效率或非退化通过。
- 新 `ar4_integration_audit.py` 从 whole server.log 检查原任务绑定、工程再认领、实际回执ID去重、累计移除/回收量、未知和验收义务、保留任务范围、资源状态/运输容量的部分一致性；接入 suite-results。缺失、重复、错误、未知或容量饱和需复核；末尾仍在执行的工程只记录，不算失败或成功。
- 日志一致性不能独立验证真实世界效果，更不能证明缺少日志的能力不存在。分析不以 ACTIVE_TASK 比例代替产出。标准实机方案见 FIELD-GATE-16.md；本轮只建立/测试工具，不开始游戏世界。

## 5. 实际验证
- `javac 21.0.12.1`，`javac --release 17` 编译 369 个 Core 文件成功。
- Java smoke 175/175 PASS；新增 IntegrationBoundarySmoke，16个 Actor 身份验证准入期间变更约束拒绝、无关计划保留、4096事件截断可见、取消拾取的部分回执、项目容量和跨任务继承义务。不是16个真实游戏 Actor。
- Python 146/146 PASS，新增7项工具回归（固定16、旧类清除、输入指纹变化、回执再认领/重复/未知/饱和、新标准门缺项拒绝）。Python 启动期有无关 spreadsheet warmup 警告，测试退出0。
- NeoForge 43文件 JavacTask.parse 通过（仅语法，无符号与类型解析）。
- 实际离线 Host 构建门退出2，缺少 Gradle 缓存。无 Host JAR、无实机/运行成本证据。
- 完整执行记录见 VALIDATION.txt、BUILD-RECEIPT.json。

## 6. 交付门及遗留
14I 交付整合增量源码；14D–H 的 Core 及 Host 源码迁移不能因此视为全部五层符合性已证明。新旧控制统一、通用资源池、跨任务/世界重启持久化、完整迟到原生效果对账、全生产链瓶颈分析和真实性能仍有差额。
14J 首要条件为实际完整 Host build + JAR 身份门通过；然后才可安排用户固定16 Actor的实机。未通过构建时应继续修复或明确阻塞，不应要求用户安装未验证的 JAR。已通过的 Core 测试不代替原生测试。未登记上游研究成果。
