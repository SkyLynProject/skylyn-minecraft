# AR2-07 验收与公平对照

## 工具
```
python tools/async_evidence.py candidate.log
python tools/async_evidence.py candidate.log --baseline baseline.log --conditions conditions.json
```
输入为每次完整、单进程日志。对照条件 JSON 至少提供 world_sha256、seed、actor_count、policy、radius、ticks、host_version、hardware、scenario。工具验证字段、Actor 数量、可观察窗口长度，输出计时差和日志中独立组织 Task 接受数差。条件声明不等于证明初始世界一致；独立 Host 观测、实际物品/世界变化、故障情况、完整 JAR hash 和控制变量必须另行核验。计数 reset/不同运行需分别分析，不能用未验证的日志信用证明产出。工具永远保持 E1 UNTESTED；只支持当前已有的有限日志证据。

## 真实验收矩阵（均未运行）

| ID | 场景与实际判据 |
|---|---|
| AX-01 | 5/50/500ms 计算延迟注入：Host 不等待，及时结果带正确身份，迟到不提交 |
| AX-02 | 撤权/重新分派/重启后返回旧建议：不复活原控制、无旧效果信用 |
| AX-03 | 同一有限查询内多个合法部分候选、预算不足和超时，完整性不伪造 |
| AX-04 | 实际配方更新期间不发布半更新分析；旧候选重新验证，原生规则优先 |
| AX-05 | 来源、库存、站位及授权变化，必要时重算，无关变化不触发全局刷新 |
| AX-06 | 已有可行任务、改进候选到达，保持合法有用工作；无效旧方案不能继续 |
| AX-07 | 4/16 Actor 并发、队列满、取消、局部失败，其他有效工作推进 |
| AX-08 | CX0/CX4/CX5、LX/RX 与实际生产、任务时间、损耗及尾延迟回归 |

建议 AR2-06/07 使用同一 NeoForge/Java、同一初始世界克隆、相同4个 cognition worker 上限、同硬件、相同权限/半径/随机条件、相同有效游戏 tick 预算，分别重复单 Actor、4 Actor、16 Actor 场景。先完成 CX0/CX4/CX5 真实功能门禁，避免用低开销但无产出的版本取得虚假优势。至少同时报告实际采集/合成/建设/交付、资源消耗和残留、时间至首个合法候选及真实成果、主线程时延、排队和失败、总 CPU 和 wall time；独立实际观测优先。当前没有真实服务器或故障注入 runner；并发测试使用真实 Java 线程与 latch，不是 Host 多 Actor 测试。RM-009 的宽容度驱动连续优化和通用信息价值工具后续仍需完善。

## 确定性测试
`AdviceRuntimeSmoke` 实际运行单 worker/FIFO 多请求测试、队列拒绝、取消后未退出的 worker 占用保护、过期排队请求移除、不同身份拒绝匹配、可提前返回不完整结果；以真实核心配方规则验证两个部分候选均返回、总节点预算和已过期请求不展开。Python 两项测试覆盖计数、预算告警和受控对照字段；合成日志不等于实机。
