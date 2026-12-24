# AR4-14D — 持续委托、控制权与恢复（核心候选）

状态：CORE PASS；HOST BUILD BLOCKED（离线构建门 30 秒超时）；HOST FIELD UNTESTED。
下一轮 AR4-14E；标准综合实机节点 AR4-14J，固定 16 Actor，不要求 1/4/8 人差分实机。
本轮未更改冻结 v2.0 或其他仓库。

## 固定来源与采用
- Minecraft 输入 `skylyn-minecraft-m62.zip` SHA256 `7a5bee4a9ec118fbc77eefa9b09135a7a5191524a6e01eb3eff86b85be5dc022`。该包实际包含 AR4-13 与 AR4-14A/B/C；无 `.git`，不得宣称保留或产生历史提交。
- SkyLyn 主仓库 HEAD `0a44fc14dfa63895e2c2a3e9413716a9b8d2d416`；原包 SHA256 `dabea7afa49c638739e80f39feb5a3a0e41aa2ff490c8335eb89b7336e26ceed`。
- 采用方式：依据公开给本轮的规范和研究方向，独立实现本地 Java 控制契约；不复制主仓库实现。v2.0 仍为冻结基线，DR-002 0.2 的 A01–07 是研究候选。
- 查阅入口：主仓库 AGENTS、ARCHITECTURE、CONTRACTS、INVARIANTS、INTERACTION、L0-SDK、REFERENCE、CONFORMANCE、PROVENANCE、README、DR-001、DR-002、Skill 0.5.0 / QUICK-REFERENCE。适用路由 AUTH-01/02/04/05/06、ORG-01/03/05、LIFE-01/02/04、EXEC-01、ENG-04/08/09/13/15。重点 D01/D03/D06；D02 的 L1→L4 直接控制是版本候选，本轮未实现或冒充冻结契约。
- 本地代码不引入新外部依赖。

## 原始缺陷与实现
1. ProjectLedger 原来在每次 bind/release 时增长整个工程 generation。现在 ProjectDelegation 以独立 UUID 关联 actor/project；普通加入、退出不改变全局 generation。重新绑定生成新身份；阶段变更和生命周期变更仍有全局代次。ProjectPlan 必须明确携带委托和 allowedActions；已删除旧的隐式全动作兼容构造器。
2. ProjectControlPlane.submitPlan 是 L3 本地计划登记，不产生新的 L2 选择。替换计划不取消合法委托或已提交动作；同 ID 重放、错误阶段及旧委托被拒。释放不属于该工程的工人不会删除其实际计划。
3. 删除 ProjectActionPermit / authorizeAction / completeAction 和仅靠 actor 的 reportProgress。改为 submitAction(action, now, Host)，复用 AdmissionPolicy 全项 fail-closed 核验；向 Host 传递当前计划和有效约束。核验后再查控制权，登记未决回执后才调用 native submit。返回 SUBMITTED、NATIVE_REJECTED 或 UNCONFIRMED，不视为真实产出。Host 是可信适配器边界，必须实际解释约束和检查授权/资源/规则。Core 本身不具备 Minecraft 原生观察。
4. observeAction 区分 CONFIRMED_EFFECT、CONFIRMED_NO_EFFECT、UNKNOWN。未知保留单 Actor 冲突 hold；已撤权后迟到效果留在结构化 Settlement，不能自动记入新委托；同一有效委托下更换计划不丢失合法已提交效果。跨 Actor 乱序观察不因其他成员较新的 tick 而失败。重复动作和回执拒绝；真正共享阶段切换和工程验收前必须结算相关未决提交。
5. reportBlocked/requestSupport 只报告当前局部问题，不自动释放工人。明确的 blockProject/pauseProject/abandonProject 才影响整个工程。终态不可重新开启。当前 ProjectDirective 中生命周期枚举保留历史类型，但新 API 拒绝将生命周期命令仅登记为字符串；使用明确生命周期方法。
6. ProjectControlPlane.Checkpoint 在内存保留工程事实、未决动作、已结算回执与约束；不恢复旧计划或委托。恢复先暂停；RecoveryEvidence 必须关联工程当前 revision，检查 AUTHORITY/RULES/PROJECT_IDENTITY/WORLD_STATE/RESOURCES/CLEANUP_OBLIGATIONS/IN_FLIGHT_EFFECTS；缺项、未知、陈旧或仍有未决提交不得启动。完成重验后新绑定。当前 checkpoint 不是磁盘序列化，不能承诺重启崩溃持久化。
7. 旧 ForestryProject 阶段 smoke 迁移到新接口；仍是数量观测的旧模型，未宣称真正林业自治完成。

## 权责、实际宿主路径与限制
- L2：工程生命周期/成员承诺/正式约束；L3：计划/局部报告；L4：确定性准入与提交/观察；Host：真实规则、授权、原生效果。
- 真实入口 SkyLynMod.tick → SettlementSession.tick；SkyLynMod.stopTasks、MoveSession.stop、MiningSession.stop、ProductionSession.stop 是既有停止路径。MiningSession 使用 destroyBlock；MoveSession 操作 getMoveControl；ProductionSession 有既有 IntentRuntime + AdmissionPolicy。AR4-14C 项目控制平面尚无 NeoForge 调用，本轮未将这些既有入口与新项目控制并行启用；否则会有双写风险。14F 必须进行单一控制入口迁移与真实原生证据适配。
- 保留原 Gradle/TOML/旧日志运行时版本 0.4.0-alpha.14，保持既有 build_gate 版本匹配；发布归档及文档标记 AR4-14D 核心候选，不将其称为新增宿主行为的版本。
- 约束文本须 Host 解释；显式上层接管尚无真实 native stop/quiescence 证明；未决冲突 hold 无自动超时解除；未知不能猜测关闭。当前记录、ID 去重集合、事件历史无上限持久化策略，需在 14I 评估；共享阶段仍是项目级，局部阶段/动态专业自治交给 14F；资源所有权/多工程冲突交给 14G。
- 恢复证据由未来 Host 适配器提供；本轮测试为模拟证据，不是世界真实核验。旧效果只能历史记录而非自动计入任务，后续对账可由 L2 根据真实世界事实另行结算，防止漏计或重计。
- 未经验证不改变原生调度器、移动、挖矿、生产、战斗、地形、库存等旧路径，不能因此断言无实机退化。

## 实际验证
- JDK 21.0.12.1, `javac --release 17 -d <classes> <all core Java>`；354 个文件编译成功。
- 逐个 `java -ea -cp <classes> skylyn.minecraft.core.<Smoke>`：166/166 PASS。
- `python -m unittest discover -s tools -p 'test_*.py'`：139/139 PASS（Python 启动时无关 spreadsheet warmup 警告，unittest 退出 0）。
- `python tools/build_gate.py --gradle wrapper --offline`：30 秒超时，BLOCKED；未完成 NeoForge 编译，无 JAR，无游戏内验证。
- 新 ProjectDelegationSmoke：固定 16 Actor 同一工程；逐个加入仍保持其他计划和回执、错误工程释放、单人阻塞、未知 hold、撤权、迟到回执、乱序观察、旧计划重放、硬准入拒绝/未知、检查中撤权、拒绝后的真实结算。
- 新 ProjectRecoverySmoke：未决回执 checkpoint、保留成果/债务/约束、重启废止旧权、未知不放行、恢复证据缺项/过期拒绝、重绑定、防重放。
- 更新 ProjectCoordinationSmoke、ForestryProjectSmoke，保留旧核心能力回归。详见 VALIDATION.txt。

## 上游研究候选（未登记/未发布）
候选经验：区分项目 generation 与成员 grant，局部重规划与已提交效果分离；以未决提交为主体冲突 hold，拒绝不等于无效果。证据只覆盖 Core；不能把模拟当作 Host 符合性或性能实证。采用与贡献待主仓库授权登记，来源以输入哈希、归档及文件路径定位。

## 后续
14E：L0 模块注册/发现、版本与类型化机制查询。14F：迁移真实宿主控制路径、原生效果、工具/树叶/掉落物/垫脚；14G 资源协作；14H 战略；14I 整合与性能/退化治理；14J 16 Actor 实机验收。
