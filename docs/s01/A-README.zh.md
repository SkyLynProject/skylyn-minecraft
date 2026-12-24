# S01-A · 组织稳定：源码候选与反例

## 输入与权威
- Minecraft AR4-14J `skylyn-minecraft-ar4-14j.zip` SHA256 `10980fe37714974c0b537f714b619ab13ff1056b7bb7de24284550ad5cb99b89`。
- 维护者提供的主仓库 SkyLyn 0.12.2，commit `61f4eaf045023c7ba4a8f39ee6c8198c401d282d`，归档 SHA256 `24e604e00df05ce307722658ea84de9e5bf03bac495770e055d3e012104b4397`；本轮读取工作区 `s01-a-work/spec/skylyn` 的供应快照，不修改主仓或假定本地同级路径。
- 读取主仓 AGENTS、Skill、testing、adoption、INVARIANTS、DR-006 原文及知识 lookup AUTH-06、ORG-01、ORG-03、EXEC-02、ENG-09。使用 ACTOR-04、TASK-05、DEC-02、AUTH-04、EXEC-01/02/03 的相关边界。DR-006 为研究候选，不提升为运行时合同。
- 真实失败日志 `debug.log` SHA256 `c9f8cdb37a039096c2a2667eca8bc1f112e38f8578250faeaf4381ce84dc557c`，AR4-14J。只记录用户日志的派生统计，不分发原始私人日志。

## 已核对的问题
14J日志：166次 `L3 blocked; L2 releases member for existing goals`，其中133次 `alternate_ready=false`、33次 true；释放理由对应当前使命仍有效。DELIVER:general 的无替代释放33次，RECOVER:materials 30次、RECOVER:general 18次、SUPPLY:terrain 16次、FACILITY:materials 10次。不能据此声称133次在新版本中必然变成成功作业。
实际路径：`SettlementSession.choose -> commitBest -> IdleWorkAdvisor.reconcile -> closeMission`；旧规则第五次阻塞检查即可释放，即使没有可替代工作。closeMission 取消原建议、清除局部方案、解除求助和实际承诺。原有 `roots`、`districtTripOffers`、`expeditionOffers` 在持有使命时通常仅为当前使命生成方案；普通 survey 生成也受现有名额限制。alternateReady 因此未充分检查其他可能合法工作。`districtDestinationLive` 原有配送提示仅检查个人剩余量和仓库存在，可能前往已知装不下实际货物的仓库；此为源码缺陷，不将其冒充已证明的14J运输根因。

## 本轮实际代码差异（A）
- `IdleWorkAdvisor.reconcile` 不再仅凭空候选查询次数释放使命；已有实际可接替工作、正常完成、独立条件满足、失效、撤权、原有有界规划/无信用预算仍保持不同处理。保留原生在途和安全优先，不修改动作 tick 或创建新的任务所有者。
- `SettlementSession.localOfferGoals` 在任务空闲且已有阻塞检查时，以原有配方查询、district/resource hint 发现其他当前合法可用目标；不分配或运行它们，仍由原有 `SettlementCommitments`/`WorkDirector.Ledger` 正式分配与准入。当前已验证配方后缀保留在原8个根的预算内。已有活动作不进行此类任务切换。
- `assignmentCandidate` 用实际候选合法性、positive benefit、冷却、声明、原有 scope 判断统一初始分配和替代判断；普通独立探索仅匹配 SURVEY，既有 PRODUCTION/FOOD 专用回退保留。新的替代路线不沿用旧使命的 visited/retired lead 历史；真实执行仍匹配当期 scope。
- 若当前工作无有效候选且已有合法探索名额，允许通过原有 frontier/观察路径发现探索替代，不增加探索名额、不制造移动。若替代被采用，原使命释放后由后续正常决策重新观测并分配，不能重放旧建议。
- 保留未决帮助，真实过期或未有有效请求时沿既有帮助接口尝试刷新（100tick原有报告/请求节奏）；无替代时不会只因五次查询关闭请求。实际有新条件仍按原实现重验。
- 配送分配按成员实际可交付剩余量；个人条件已独立满足时释放已无需要的配送/地形物料使命，零信用。调用现有 `WarehouseCapacityAdvisor.mayApproachForDeposit` 判别实际所携物品已知无空间的仓库；未知容量不等于已满，可为合法观察保留接近机会。真实入库仍按原生库存及预约校验。
- 版本标识 `S01-A / 0.4.0-alpha.17`，综合 suite 标识 S01-16；兼容旧 AR4-14J-16 证据解析，不改变旧记录。S01-F 将完成新验收指标的证据和复核，目前工具不自动判定S01综合通过。

## 可验证反例
在相同 Core ledger 与新回归测试上，替换为原14J的 `IdleWorkAdvisor` 类，实际退出1（断言：empty probe is not a replacement）；使用S01-A类退出0。该反例明确识别一条实际 Host 所调用的错误规则；16身份为模型样例，不代表真实16Actor宿主实机。
`WarehouseCapacityAdvisorSmoke` 验证已知满/合并余量/其他仓库/未知容量/无货/不可用与错误类别；原有正常排序及扩容测试保留。

## 实际验证边界
- Core 370个Java文件实际编译 PASS，176/176 smoke PASS。Python 149/149 PASS。Host 43个Java文件 JavacTask.parse 语法 PASS。
- 实际离线构建门 BLOCKED：本环境没有缓存的 Gradle 8.10.2 wrapper 发行版。JAR、完整 NeoForge 类型检查、实际原生效果、性能和综合实机均 UNTESTED。
- 仍须验证：当前使命一直无真实替代或帮助时可能继续等待，原有有界退出仍保留；实际替代候选可能在下次选择前失效；扩展候选发现可能增加计算成本，现有8根与3路线候选预算保留但尚无实际测量。原来放置、矿业、回收、站位、主动探索、建设本身尚未被本轮证明恢复。
- 本轮只恢复实际控制衔接中的一个缺陷族，不宣称S01目标完成，不让用户中途重复实机。继续B时必须以原始物理执行链和实际回收效果为重点。
