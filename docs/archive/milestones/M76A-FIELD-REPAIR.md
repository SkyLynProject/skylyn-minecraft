# M76a — 实机反馈驱动的集中修复
版本：0.1.0-alpha.76.0
基线：M75f，用户提供的 debug.log（实际加载 alpha.75.5，NeoForge 21.1.252）。

## 实际基线
16 Actor，FULL，注册 tick 318，结束 tick 2913，2595 tick。
408次决策：SCOUT 173，PRODUCE 98，HAUL 51，ACQUIRE 45，SEED_GATHER 34，FACILITY 3，PICKUP 2，INSPECT 2。
32次采种结果共4粒，28次零产量。196次FARM_BLOCKED，其中22次已有种子、锄头、128个集体水源记录但无农地候选；无TILL、PLANT、HARVEST决策。
15次木镐及14次木锄的L3_PLAN_ADVANCED制造收据。末次基本镐覆盖15/4，铁矿工具覆盖0/0。
25次工作量报告平均assigned=7.4，不等于连续工作时间。407条结束移动记录中373次ARRIVED，26次INSUFFICIENT_EVIDENCE，8次BLOCKED_RETRY_LIMIT。
156次SURVEY_RESULT中31次gain、125次no_gain（所需证据口径）；12次ACQUIRE INVALIDATED，11次NO_RESOURCE_APPROACH。29次资源回收收据49件确认物资。7次精确材料请求、4次入库收据。
3个设施登记（一张工作台、两个箱子）。16次森林树桩记录、无补种记录。
本次未启用完整研究快照，不能将缺失的独立效果记录或未观察机会认定为能力失败；不能直接比较不同种子与运行时长的历史测试。关服撤权不是运行期失权证据。

## 实际修改
1. CultivationSupplyAdvisor.hoeNeeded：当前成员持有真实小麦种子才建立木锄生产根；已拥有可用锄头不再提出此根。并未移除已有锄头，不保证跨成员农具转移。
2. SettlementSession.farmOffers：保留32个原局部轮换探针，最多增加24个围绕最近4个当前已知水源的水岸候选；候选仍在10格观察范围内，检查真实水、土地、自然土壤、光照、视线、通行、占用、设施、预约和冷却。不加载区块，不扩大授权。水岸几何仅是建议，不证明可达。
3. soilRejection：区分LAND/COVER/SOIL/WATER/LIGHT/SIGHT/OCCUPIED_OR_ACCESS/FACILITY/NO_STAND等原因，沿用重复交通及中心通行/设施保护，不再仅凭一次历史经过永久排除农地。仅当已有种子和锄头且没有直接合格农地时，允许现有SEED_GATHER作为限定的短草清理候选；执行前重新核对当前CULTIVATE使命身份和实际现场，不清理任意植物、不保证产种、不直接生成耕地。仍使用现有耕地、播种及原生物资收据。
4. 资源候选：原先在实际方块、视线、任务排他及冷却核验前即消耗每种资源名额，现将名额计入移至核验后；每次至多考察64个近距候选、至多提供30个资源行动、每输出6个。采集INVALIDATED也应用已有300 tick集体位置失败冷却。未定位所有INVALIDATED原因，可能暂时跳过仍可采集目标。
5. 修正遗留的M69c召唤提示为M76a；不代表日志的旧提示导致加载旧版本。

## 验证
Java核心125/125；Python工具77/77；305 Java源码语法解析零错误。扩展现有CultivationSupplyAdvisorSmoke覆盖种子驱动锄头依赖与水岸几何边界。无Gradle，未执行NeoForge宿主类型编译、运行JAR构建或真实M76a测试。源码修改不能宣称改善已发生。
保留原授权保护、任务身份、原生资源与真实效果边界。32+24探针、最近4水源、64资源候选及重试冷却均为实验预算，有额外扫描开销风险。

## 复验优先项
同一环境、同样16 Actor空手开局、相近tick窗口。首先看TILL/PLANT实际出现与FARM_BLOCKED rejects分布，其次木锄/木镐制造数量、资源INVALIDATED和NO_RESOURCE_APPROACH、探索有效证据和实际任务人数。首次约2600 tick仅用于启动对照，不能证明长期自给。若仍无耕种，依据rejects逐项定位，不继续叠加玩法。日志需实际版本与真实操作，不要求逐一重测旧中间版本。
