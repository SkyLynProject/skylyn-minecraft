# M70a / 0.1.0-alpha.70.0 — 架构整合与证据验收门

基线：M69c；本轮不是新一轮动作脚本扩充。沿用“优势而非胜利、部分托管、任务内自治、计划外事实升级”的研究原则。

## 实际修改
1. 修复 `build-host.ps1` 仍匹配 alpha.67.0 的旧 JAR 验证条件。版本统一为 alpha.70.0；`skylyn version` 不再错误标记 M69b。
2. `tools/build_gate.py` 提供跨平台核心测试、宿主构建和 JAR 身份门。验证 Gradle 版本声明、NeoForge metadata、游戏版本文本一致，拒绝多份或旧版运行 JAR、缺少核心类的运行 JAR；输出 SHA-256。`--verify-only` 仅核对已有 JAR，不代表本次成功编译。
3. `tools/server_research.py` 将运行时间窗口与自治结果分开。须观察全部指定成员 REGISTER、同组、指定委托、运行期间无已登记成员 REVOKED、每个采样点数量正确、完整时间窗口、正常退出。关闭服务器时的撤销不计作窗口内失败。
4. WORK 日志使用世界 gameTime，而 PERF 使用 MinecraftServer.getTickCount；不混算两种时钟。首个全部成员登记后的 PERF 样本为测量起点。宿主启动时重置性能统计累积器。
5. 重复 HEAT_LOADED 或已终结炉批次的后续事件不再重开或覆盖批次证据。保留原有援助/物流/恢复证据分离。
6. `runtime_window_pass` 只表示观测窗口合格，`autonomy_pass` 固定为 null（尚未判定）。不是自给自足、性能或优势的证明。

## 五层源码审查（非完整宿主类型验证）

| 层 | 本轮核查的现有路径 | 结论及后续 |
|---|---|---|
| L0 | RecipeNeedAdvisor、PlayerAidAdvisor、ProductionSession 的捕获规则与有限求解 | 顾问提供可行性和保留量，不直接授予任务；目前仍是有限证据与原版白名单范围，需补充递归技术条件及 Mod 支持 |
| L1 | SettlementSession.planGroup、委托约束及目标列表 | 存在目标选择路径，但目标生成仍含具体生存策略，不能称为开放式通解 |
| L2 | selectMission、SettlementCommitments、WarehouseLedger、共享设施和任务预约 | 目标匹配、资源预约和协助机制存在；端到端材料预约、跨库存事务及公平性仍需验证 |
| L3 | choose、commitBest、advance、finish、requestSupport | 局部选择、抢占及重规划路径存在；SettlementSession 仍高度集中，需以任务轨迹证实实际自主性，不能仅凭类名判断分层 |
| L4 | CraftBackend、NativeHeat、MiningSession、PickupSession 等 | 原生规则及库存效果核查存在；M69c 的 craftAdvised 直接调用 CraftBackend，未走 ProductionSession 常规 IntentRuntime 路径；目前依靠外部任务检查、当前配方及消费保护，不等于统一准入链路，后续需整合并实机确认 |

尚未证明完整五层架构的所有接口均隔离；不宣称已修复所有架构缺陷。未改变成员上限、委托、任务预算或生产策略。

## 本轮验证
- Java 21 环境，`javac --release 17` 编译核心及测试：87/87 核心 smoke 程序通过。
- Python 工具测试：20/20（11 个既有，9 个新增）。
- JDK JavacTask.parse：231 个 Java 源文件，0 语法错误；不做宿主 API 类型解析。
- 无 Gradle、无 NeoForge 依赖缓存、无已安装的独立服务端：未执行完整宿主构建、真实服务器试验或性能验证。
- 本 ZIP 是源码快照，不是已编译 Mod JAR。

## 下一轮
M70b：完成真实编译、启动与独立服务端自动化场景验证。先修复宿主编译错误，再通过真实世界/库存快照核对日志所声称的效果。M70c：相同种子、固定起点及配置下进行 1/4/16 成员多次长时对照，检验生产、饥饿、任务阻塞、授权保护及计算开销。
