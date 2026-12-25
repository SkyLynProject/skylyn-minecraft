# S01-L · 集成验收与原生 Tick Sprint / alpha.28

## 研发边界

直接基线：S01-K 完整归档 SHA256 `d38cd91da9288b05ef86882c02530a9a44bfec30a5196f1fdec46614d3470587`。累计基线：维护者提供的 S01-G 源码归档 SHA256 `a99def8e2bd5a05daecd2177968574c7844a69aadc0ed3b38659e7a76bbfb650`。G 实跑 JAR 与该源码归档的构建身份差额见 H，不将其视为精确版本对照。

本轮是 H（生存及自然水源农业）、I（物流真实需求与在途）、J（矿业）、K（局部求解与实际首步）的集中集成节点。保留此前实际行为、原生执行权限和既有账本；不为提高验收数字增加生产指令、提前发物资或重写智能。主仓 pin `61f4eaf045023c7ba4a8f39ee6c8198c401d282d` / Skill 0.12.2 沿用；本环境缺主仓原文，未重新核验或修改。

## 实装

- 完整版本标识 S01-L / 0.4.0-alpha.28。Host 的 FIELD_START 记录真实世界 tick，原生 Actor 状态采样新增 worker_generation；这些只读字段不改变执行策略。
- server_research.py 新增 `--tick-mode sprint`：独立专服控制台直写原生命令，不需要玩家登录或 OP。16 人注册完且第一个 PERF 样本存在后才发送 `tick sprint <预算+200>t`，查询命令反馈；权限、命令拒绝、未确认或窗口缺损明确失败，不退化为伪成功的普通模式。实际测量边界是第一份共同样本起的完整 24000 tick，并非 sprint 参数或墙钟。
- playability_suite.py 接受同参数；正式固定场景必须是真实默认出生点、radius24、seed19970823、16 FULL、24000 measured ticks 的全新生存世界。fixture 配置 op-permission-level=3 只定义未来 OP 的等级，并不赋予玩家 OP。只使用本地专服，无 RCON；记录 allowlist 配置、命令和反馈，保留自动归档。
- 重验建置身份（实际构建输入 SHA256、JAR SHA256、运行标识）、连续每100tick性能/实际人口样本、真实世界 tick 和 server tick 的稳定偏移，以及 FIELD_START 身份。测量分母固定，状态计数用相邻原生采样差量、generation 边界核对，缺样/复活/未知差量明确保留未知；不把 ACTIVE_TASK 当实际有效工作。
- s01_field_review.py、export、acceptance 统一起点和窗口，新增精简证据、归档及机器可读评审。EVIDENCE_READY 只代表证据就绪，autonomy_pass 保持 null。原始证据独立核验后再给自治结论；失败同样打包。
- realtime 仍是默认模式。sprint 加速模拟时间，不是更改随机刻、提前发资源或改变试验规则。真实异步路径/线程/墙钟条件可能不同，报告运行模式，禁止将不同模式下的表现直接认作版本因果或 TPS 改善。

## G 原始证据重新对齐（历史非 L 实跑）

参见 L-G-ALIGNED-REPLAY.json，原 server.log SHA256 `828e269043609881a20c1d812db1aae473485762d96a0e2f82f94645fa956d76`。从 server tick 200 到 24200，241 个性能样本、241 个状态样本；只有20个全员 live 状态样本，世界/服务器时钟检查无差错。384000 Actor·tick 应有预算，361900 已记录，22100 未知；ACTIVE_TASK 163520（占总预算42.58%，不是有效工作率），SCOPE_MISMATCH 94812，NO_LOCAL_OFFER 73103。严格任务边界实际获取下界原木74、石材0，非总产量且不能借此断言没有任何石材。原始工作分类/后续释放及真实仓储转移详见 JSON。与 K 的统计略有差异是窗口纠正，非能力变化。自治未验收。

## 验证与交接

见 L-VALIDATION.txt、L-BUILD-RECEIPT.json。下游只执行应用、构建、实机、自动归档；不自行修改智能代码或试验判据。使用 L-EXECUTOR.zh.md，按 PLAN.zh.md 原有指标评审，维护者不需要手工筛选日志。完整 Host 构建及真实16人试验仍需具备 JDK21、Gradle/NeoForge依赖的本地执行端完成。
