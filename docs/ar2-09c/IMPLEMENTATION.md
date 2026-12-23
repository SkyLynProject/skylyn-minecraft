# 研究采用与实际路径

## 依据与责任
从用户上传 skylyn.zip 主树运行 skills/skylyn-development/scripts/knowledge.py --repo <main tree>，实际查询 lookup "跨任务 真实进展"、show ORG-09、show LIFE-04、case CAP-S03。原设计 RM-020 §3–5 与 TASK-01/03、EFFECT-01/02 对照，RM-013/018/019 作为相关研究方向。主树 CAP-001 贡献记录为安全摘要索引，来源 commit 44af3a6acb413c7b36c96c45373c210e450dbbb0；原候选构建BLOCKED、host/transfer UNTESTED。未复制受限原件。实际源项目报告和原生运行结果仍不宣称独立核验。冻结规范不改。
L0提供观察/候选，L1保持原目标政策，L2管理现有使命及协作关联，L3保留有效局部线索/条件，L4原生操作与原授权、租约、观察检查不变。

## 09a — 进展而非活动
- `ObservedWorldMap` 原 resident sector 与 cache newCell 不等于首次发现。新增运行期共享的 distinct sector set，最大65536；已见sector因缓存淘汰再进入不计首次。达到容量后不继续宣称新发现。旧 observedSectors/newResidentSector 保持原意义。
- `SettlementSession` SURVEY_SAMPLE：普通 frontier 成功需相关资源证据或本Actor首次观察共享新sector；有明确调查目的时需对应资源证据。共享地图格增加仍记录，不再单独验收。一般探索有价值；群组真实木材、农业、矿物、食物信息缺口可选择调查focus；EXPLORATION委托保留一般frontier。资源证据现有4096缓存的淘汰和相关性仍有局限，非完整信息经济模型。
- `MissionProgressBudget` 新 condition(id,key) 每使命最多32个不同条件，一次性降低无credit计数2，不给使命credit；不延长原硬时限或24步上限。普通EXPEDITION_APPROACH/DISTRICT_APPROACH不再直接豁免预算；只有确实重观的资源目标与已被当前配方/任务scope标注且实际净获得的物品可提供去重条件证据。取得同类物品仍可能有价值，但不会重复获得该项特殊豁免。保留实际验证过的局部计划推进及热处理/灌溉规则。不是硬性限制移动次数；旧有限无credit预算现在可能较早暂停长距离合法运输/探索，需要09d真实成本与路径研究。保留任务中间实际成果。

## 09b — 有效目标的持续关注
- `leadIdentity` 使用资源/设施目标身份而非中间leg端点。当前使命的可行旧资源lead在已生成的合法候选中优先；`expeditionOffers` 对已有候选重新排序；`commitBest` 仅在无当前优先实际行动时保留相同lead。不是强行在八个已有候选之外恢复不可见目标，不绕过保护/可达/冷却/授权，也不阻止紧急安全或收取已就绪熔炼。
- 当前使命关闭后清除attention；装备调查依据当前tripKind而非仅因共享日志中存在原木就默认转为矿物。普通资源探索和特定铁矿的精确目标、空间路线效率仍须09d；没有完整通用注意力模型。
- 新日志 MISSION_ATTENTION、MISSION_CONDITION_PROGRESS 与 distinct_new_sectors。未改原版完整原生生产链、配方枚举和移动算法。

## 09c — 相关任务与组织协作
- `CollectiveWorkAdvisor.rankForAssignment` 由当前L2调用，保留原 rank 作为既有价值排序：先当前确实可准入的非SCOUT初始工作，再其他可行的非普通探索工作，最后SURVEY；同tier采用原排序。只有调查候选仍可执行，原活跃使命不抢占。不是固定职业或战略脚本；该优先关系仍是实验策略，可能挤压有长期价值的探索/重要远程准备，需对照检验。
- `SettlementCommitments` 原 Assistance 关联在分派后进入SupportLink，绑定父使命、具体helper使命、相同目标key、附着时steps、原期限。允许已有活跃helper认领，不重新分派忙碌成员。一个父使命一条关联，最多活动使命规模；过期/父任务关闭/helper离开后回收。原待处理请求和认领语义保留。请求窗口从60调为600 tick，当前有协作时沿用已有有限等待规则（最多200 tick的blocked wait），不跨2400 tick使命硬时限。
- `observeMission` 在原ledger.observe成功、helper实际正credit后，才publishSupport。核对当前helper、最新确切effect、真实正数量、后于附着steps、父任务仍活跃、未到期；不使用已过去的effect或普通移动。匹配链接一次性转为SupportReceipt，接受者只能消费一次，不增加recipient credit；helper原本的credit保持。实际归因仍取决于原宿主effect核验。
- `choose`刷新设施后，`reconcileSupport`在无活动执行、仍合法使命条件下接收通知。当前实际注册工作台/熔炉方块、加载和土地准入均通过时，记录当前观察条件，重新核实配方及局部计划，最多一次解除相同条件造成的阻塞预算；不视为已可达/已使用，也不赋予新授权。其他供给、工具或任务结果目前仅记录重新核对提示（actual_condition=false），不能凭借助手的库存或产出给予接收者物品/装备，不跨任务重复计功。若实际条件未可观察，通知消费后依靠原后续认知路径；并非完整通用依赖共享。协作闭环仍依赖原有效材料运输、库存和设施服务。
- L2_SUPPORT_EFFECT、L2_SUPPORT_RECHECK 可追踪helper和父任务关系。保留原材料请求/共享仓库、Task持久化、原生交互和安全机制。本轮未建RM-018完整资源池或实现所有CAP-S03情形。

## 验证与限制
参数32条件/2计数、65536sector、600tick协作期与分派tier为有限实验选择，尚未校准。新增集合和排序可能影响运行开销；没有FPS/CPU/游戏产出改善证据。未编译NeoForge宿主类型；当前真实闭环可能仍有阻塞。08h工坊、灌溉、矿道/林业等原有限能力不扩大。没有伪造资源、任务或真实运行。
