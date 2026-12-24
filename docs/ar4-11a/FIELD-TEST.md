# 本轮实机检查（全部尚未执行）
先运行 `python tools/build_gate.py --gradle wrapper --require-clean-source`，JDK21/NeoForge 21.1.200，成功才安装新JAR。若失败提供完整构建错误。备份真实世界并使用独立新世界。
1. `/skylyn version` 应显示 AR4-11a / 0.4.0-alpha.11。
2. 原种子、原地形、16人 FULL 半径24 空手条件重放 AR4-10，记录约同一实际运行窗口，并延长到完整昼夜；不要为了展示结果人为补物资。
3. 观察 SUPPLY:terrain、TERRAIN_STOCK_OBSERVED，实际收集泥土/其他稳定料、留存且能垫脚；避免采掉脚下、农田及交通支撑。检查是否改善木材回收和工具生产，而非仅多了采土工作。
4. 独立合法试验环境有下界岩或末地石、合格工具和无泥土条件，核对选择与真实掉落。另以沙/沙砾作负例。
5. 另做有真实已走过的矿道返程的小坑试验，检查 RETURN_GAP_FILLED 的物资实际扣减与后续 RESOURCE_RETURN_RESULT；不能把填补等同于完成返程。
6. 独立测试地下合格镐用尽、旧返程路实际被一块可见石头堵塞，观察 ESCAPE_CLEARANCE_BEGIN / OBSERVED 及实际走回地面；空手不能掉落石材。无回路、撤权、支撑、液体及未知块负例保持保守。
7. 收集 debug.log 和实际观察。普通日志无原生状态/效果快照时不能独立证明收益；正式验收继续使用既有playability_suite、原生效果记录及同条件对照。
