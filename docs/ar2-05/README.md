# AR2-05 — L3 持续意图与有限任务切换

工程 `0.2.0-alpha.5`；交互契约仍为 `0.2.0`。父提交 `0d96fbb4c9f3127a820f0279f5a3010d419ddec7`。冻结规范未修改。

| 阶段 | 交付 | 状态 |
|---|---|---|
| AR2-05a | MissionIntent，一使命一持续意图，工作台沿用同一意图身份 | 主路径接入 |
| AR2-05b | 开放/精确目的与禁止动作/附带效果的组合约束 | 有限切片 |
| AR2-05c | 实际前置观察、已核对局部配方后缀、失效清理 | 主路径接入 |
| AR2-05d | 执行租约绑定、实际反馈、原生 tick 门禁、任务释放及迟到结果隔离 | 核心验证通过 |
| AR2-05e | CX5 空手工作台研究入口、验收矩阵和日志审计 | 宿主源码接入，C2未运行 |

仍使用现有 SettlementCommitments、FacilityCommitment、WarehouseLedger、LocalProductionPlan、RecipeNeedAdvisor、WorkDirector 和 host capability sessions。没有通用任意条件求解器，没有全部旧能力的原生收据迁移，没有新增玩法。开放使命的具体准入及目标效果仍采用既有宿主规则。所有阶段不能以本轮核心回归代替真实宿主验收。
