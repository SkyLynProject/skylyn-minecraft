# AR4-11abcd 实机验收（尚未执行）

1. 使用 JDK 21 在完整仓库执行 `python tools/build_gate.py --gradle wrapper --require-clean-source`。构建成功再安装唯一候选 JAR，`/skylyn version` 应显示 AR4-11abcd / 0.4.0-alpha.12。备份存档；沿用 Schema 4。
2. 原版相同种子、难度、玩家范围、16人 `/skylyn spawn_survival 16 full 24`，与 AR4-10 同运行窗口对照，并延长到完整昼夜。观察伐木完整性、实际物品回收、工作台/工具/箱子产出、无效移动与真实任务耗时，不以增加采土次数/任务数作为成功。
3. A：无手持工具，近处可安全取得泥土；检查 TERRAIN_STOCK_OBSERVED 和实际背包。无土环境分别测试有正确工具的下界岩、末地石及圆石；沙和沙砾必须拒绝。只有生产保留物资时不应把其误算为可用工程储备。放置一个实际消耗一件。大堆同类掉落按缺口收取。
4. B：建立一格坑、可清除的单格泥土/天然非持久树叶障碍及台阶，设置在真实资源/设施交通中；观察 TERRAIN_TRANSIT_BEGIN、TERRAIN_GAP_FILLED / TERRAIN_CLEAR_OBSERVED、TERRAIN_STEP_OBSERVED、原任务结果。没有实际到达目标不得计成功。对照绕路较便宜的场景；普通已可走的道路不施工。
5. C：在已经建成且记录的道路/矿道地面移除某个合法测试块；另在模板通道的一格浅坑等待合法观察。ACCESS_REPAIR_OBSERVED 后检查物品扣减、稳定支撑、其他 Actor 实际经过。旧项目记录不等同于新世界的建筑；测试重启后历史资产须重新确认。
6. D：隔离洞穴测试中，先允许正常矿道返程，然后在深处耗尽正确镐，堵住原路。测试含已知回路、有可见向上替代路线、无已知历史回路三个案例；观察 ESCAPE_MISSION_BEGIN、ESCAPE_CLEARANCE_BEGIN mode=empty_hand_no_loot、ESCAPE_CLEARANCE_OBSERVED、RESOURCE_RETURN_RESULT status=ARRIVED 实际位置。空手石头不得产生石材信用。
7. D 救援：无支撑料的 Actor 报告可见单格缺口；另一 Actor 在合法使命内观察同一缺口并有工程料。检查 TERRAIN_DISTRESS、ACCESS_REPAIR_OBSERVED、RESCUE_ACCESS_REPAIRED、受困 Actor 后续真实返程。没有可达支撑、工具/材料供应或授权时保守报告未完成，不应宣称任意搜救能力。
8. 反例：禁止地形编辑的精确任务、撤销授权、mobGriefing=false、人类保护区、已有房屋/农田/支撑、液体/落沙、区块未加载、原生事件取消、效果不确定、同一格竞争。不得破坏或虚构效果。失败移动不应无变化地反复提交相同返程边。
9. 收集 debug.log、客户端观察、服务端性能和工具/库存状态；正式对照使用现有 playability_suite、原生效果及状态快照。离线回归及日志诊断不是实机验收，AR4-12 仍需解决生产停滞和探索效率。
