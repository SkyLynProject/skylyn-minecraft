# 实际异步路径及预算

## 源码审查与改动

1. `host/SettlementSession.java::ruleOffers/aidRuleOffers` 原有 Future 以规则、库存、工作站、roots 等作为匹配条件。普通建议没有显式 Actor 代次/授权 epoch/Mission/Intent 身份，且来源证据变动后依赖重新验证。`host/ProductionSession.java::advise` 原共享 executor 通过 advisory.size<=4 控制请求；`Future.cancel(true)` 可能在任务实际退出前令 future.isDone 为真，无法证明计算资源释放。援助与普通建议的请求生命周期不完全相同。
2. `core/AdviceRuntime.java` 新增工程运行时（非第六智能层），仅处理不可变快照、请求 scope、计算函数、队列与指标。scope 含 Actor UUID、generation、authority epoch、当前 Mission/Intent ID（尚未分派时为空）、配方 revision、ordinary 或 aid:<request> channel。Host 消费时核对当前 Worker、scope 与任务/输入 key。实际动作仍要通过旧 `RecipeNeedAdvisor.revalidate`、合法来源、配方/库存/工作站原生核对，不把建议当授权。旧异步寻路、采矿估计、营养等入口尚未全面迁移。
3. 新配方通道2 worker、FIFO 等待容量16；既有共享 cognition executor 从4调整为2，计算 worker 总上限仍4（不包含原独立存档 IO、Host 及其他线程）。每 Actor 在两类配方请求之间最多一个未实际退出的 job。队列满或同一 actor 尚有 job 则非阻塞拒绝；未开始且已截止的请求移除，取消后的运行中请求直到 run finally 才释放 actor 占用。取消/失败不使服务器等待。FIFO 是已准入请求顺序，不承诺任意 Actor 无饥饿；拒绝重试仍沿用原决策节奏，普通与援助渠道竞争需要实机测量。未迁移第三方不可中断工具的隔离。
4. `core/RecipeNeedAdvisor.java::bounded` 引入总节点预算9600、最多8 root、最多64 source、每 root 最多8个部分依赖子查询；full 和 partial 共享节点计数，而非各部分分别重复使用完整预算。保留每个已获得的有效 partial 候选，不由 L0 只挑最短一个；当前 L3 `best.merge` 仍负责已有的选择准则。每个递归子查询沿用 first-feasible 搜索，非全部等价配方/排列的穷举；dependencyHints 的既有有界遍历与 Java 排序/复制等不计入节点数。QueryResult 提供 explored/rootsExamined/rootsRequested/complete/deadlineReached；complete 只针对声明的有限子查询范围，不代表全局可行性或最优性。旧 plan/incremental API 保留，尚未全迁移。
5. 调用时基于 System.nanoTime 设250ms worker-ready 外期限（包括排队）；内部在外期限前10ms 进行协作式截止。已完成有效子查询候选可在外期限内作为不完整结果返回；超过外期限或取消不发布新结果。主线程仅轮询 isDone，不调用等待未完成任务的 get。线程调度、不可中断 Java 操作、GC、结果传输和 tick 轮询仍可能超时；不保证固定期限内主线程已收到或工作严格停止，且超时失去候选时不会伪装成 NO_PLAN。KNOW-08 硬期限尚未完成。250ms/9600 等为本轮实验参数，不是规范硬规定。
6. `ProductionSession.warm/captureSlice/adviceView` 保留原64配方/切片的共享 catalog 构建；开始捕获时取消旧配方计算，捕获期间不发布新配方分析，现有原生合成路径拒绝不完整 catalog。完整发布后使用新 revision。仍依赖原 recipe manager/holder 身份与1200 tick周期刷新，未实现所有 Mod 动态规则变更的即时通知；不能宣称完整 KNOW-09。
7. `ruleOffers` 相关性 key 增加当前 scope，库存、root、工作站、规则变化使旧建议失效。来源改变时当前候选重新验证；旧 negative/missing 只在匹配来源时用于原依赖提示。已验证正向候选在输入不变时刷新间隔由40增为200 tick，未找到候选仍40 tick、来源变化8 tick 后可重新请求。替换计算运行或超时时保留既有正向候选并重新验证，不强制等待未知答案，也不继续已过期的搜索。仍按 AR2-05 规则优先延续可行局部后缀；没有实现全局事件驱动感知、一般剩余代价/风险宽容度比较、动态局势阶段模型。额外复验与较慢刷新可能带来计算或成果退化，必须测量。

## 指标与边界

`SkyLynMod` 保留原 `SKYLYN_PERF` 100 tick 窗口；新增 `SKYLYN_ADVICE_METRICS` 累积计数与 `L0_QUERY_RESULT`：请求、代次、epoch、revision、channel、根覆盖、节点、候选、范围完整性、worker-ready elapsed_us、cutoff。queueNanos/runNanos 为累计墙钟，cpuNanos/cpuSamples 为 JVM 支持且已启用 thread CPU time 时的实测样本；没有 CPU 样本时零值不代表零成本。取消与过期计数可能重叠（例如移除过期队列请求），不能当互斥终态相加。实际 tick interval 是主线程采样间隔，mod_avg_ms 是 Mod 计时段，不是全服 CPU；未测 p95/p99。所有数据均待实际运行。
