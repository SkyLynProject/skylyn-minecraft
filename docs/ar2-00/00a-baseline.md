# AR2-00a — 基线固定与退化追踪

## 固定对象
- 研究权威为 v2.0 完整仓库根目录七份规范/参考文档：全部 SHA-256 与 PROVENANCE.md 一致。v2.0 整理稿未提交/打 tag，不能仅用研究仓库 Git HEAD 识别当前文档。后传 skylyn.zip 为 v1.0 历史资料；工程原 reference/skylyn-v1 原样保留，不作为 v2.0 验收依据。
- 工程基线 70a2da0b4f631e1f6716a74cfb22258d6868ad39，13 条提交，非浅克隆。原 ZIP 解包的行尾/文件模式与 Linux 工作区不同；不将其整体差异认作功能修改。从 Git 对象新克隆，确认清洁工作树；最终仅新增审查文档。输入哈希见 baseline.json。
- 工程 Gradle 配置 NeoForge 21.1.200、ModDev 2.0.107、Java 21；参考资料 NeoForge 21.1.251；原日志 21.1.252。不能默认版本等价。JDK 21.0.12.1 可用；Gradle 不在 PATH，Wrapper 指向用户 Windows 本机发行包；UserDev 与 sources 不含全部构建依赖。保留原工程版本，不擅自升级。
- 真实测试日志来自用户 M76e 环境：模组版本相同，未提供实际运行 JAR 哈希，不能证明与 Git 提交逐字节相同。

## 历史可追溯范围
| 提交 | 版本 | SettlementSession 行数 |
|---|---|---:|
| 5a126d5 | M72e | 2630 |
| 26c9cc1 | M75f | 3500 |
| cd1721a | M76a | 3545 |
| 70a2da0 | M76e | 4005 |

Git 历史是合并源码快照的历史，不是每轮 M76b/c/d 的独立提交历史。不能精确断言首次引入缺陷的 commit；可由现有提交、用户上传阶段快照及实际日志进一步缩小范围。多次提交描述重用宿主类型编译修正，说明需要保留用户真实构建基线，不能用旧 ZIP 覆盖。

## 真实症状（重新运行当前仓库分析器）
751 决策：SCOUT 565（75.23%）、SEED_GATHER 138、ACQUIRE 33、PICKUP 9、PRODUCE 6，未观察 FACILITY/TILL/PLANT。3 张工作台合成的 L3_PLAN_ADVANCED；2 个计划位置、0 个 FACILITY_SHARED；16 成员；最后报告 6 个使命。424 资源出行，414 到达，208 次资源重新观察；30416 累计 Actor-tick 中 ACTIVE_TASK 18412，非活动 12004（39.47%），NO_LOCAL_OFFER 8025。5 块金合欢原木垫脚，1 块确认拆除。完整分析结果见 baseline-log-analysis.json。任务占用、到达、观察均不等于产出；0 日志并不单独证明世界没有该方块；这里结合用户现场退化报告。日志与其他版本世界/时长不可当作公平比较。

## 已确定的代码缺口与因果限制
1. H/SettlementSession.java:2372–2394,2425–2441,3216–3257：交通>=2 与规划设施互相否决；永久受阻时 C/FacilitySitePlan.java:4–9 无改址过程。真实候选拒绝原因未完整记录，不能断言唯一根因。
2. H/SettlementSession.java:1240–1270,1435–1451,1931–1974：资源出行与建设出行竞争，成品不构成稳定任务条件，现场合成后仍反复找木。需要重构意图，不用评分补丁。
3. H/TemporarySupportSession.java:29–31,64–93,211–239：泥土/圆石优先，但允许木板/原木；MiningResources.allowed 不含泥土，缺获取廉价材料的正常依赖，下降过程可能保留支撑。
4. H/SettlementSession.java:49–100,1008–1130：共享可变状态及全量组合计算。行数是定位信号而非复杂度或性能结论。

## 本轮运行结果
在新克隆上执行 `python tools/build_gate.py --offline`，退出 2：Java 核心 130/130，Python 81/81；Gradle 缺失，宿主类型编译、JAR、C2 均未运行。工具环境另输出无关 spreadsheet warmup 异常栈，不影响已报告 unittest 的 OK；不据此认定完整门禁通过。未进行 E1。后续用户有可运行构建环境时应记录实际 JDK、Gradle、依赖锁、JAR SHA-256、世界配置及原始证据。

H/ C/ 路径缩写见 00c；旧日志与新构建证据分开归档。
