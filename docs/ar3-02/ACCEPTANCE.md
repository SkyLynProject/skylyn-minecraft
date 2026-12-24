# AR3-02 实机验证（全部UNTESTED）

完整构建：
`python tools/build_gate.py --gradle wrapper --require-clean-source --receipt D:/SkyLynTests/ar3-02-build.json`
先运行旧最小夹具，随后用独立自然世界单Actor运行（路径替换为本机实际路径）：
```
python tools/playability_suite.py --template "D:/NeoForgeServer" --output "D:/SkyLynTests/AR3-02-N1" --actor-counts 1 --require-clean-source --ticks 24000 --seed 7142026 --repeats 2 --execute-disposable-worlds
```
与AR3-01同条件运行，优先保留真实方块、库存、任务/使命、过程及耗时证据。下面为人工原生场景规范，不是本轮已执行的自动测试：

| 场景 | 验收证据 |
|---|---|
| T01 | 已观察短树，实际每格原木移除、真实掉落及库存，任务身份连续 |
| T02 | 已知上段树干被天然叶片遮挡，移除确切遮挡格后继续原树干目标 |
| T03 | 观察未知树顶，只清合法第一命中叶片；未知不算完成，无凭空资源 |
| T04 | 合法突出泥土阻挡已观察树干，真实挖掘/掉落；原地脚下支撑、农田、建筑、流体边界负例 |
| T05 | 高处需要垫高，真实材料扣除、支撑保留/下降回收，继续原目标 |
| T06 | 清障/准备拾取与待回收木材并存，木材预约不误释放，无重复领取 |
| T07 | 玩家修改、撤权、已变化目标、持久叶片、危险地形及未知原生效果负例 |
| T08 | 4/16 Actor共享同树/邻近作业冲突，实际产出、移动、耗时和主线程开销 |

真实回归要求观察原木、木板、工作台、工具、矿物等旧能力，不能只看到更多清障报告就宣布改善。未生成新的实机报告或原生JAR。
