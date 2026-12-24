# AR3-05 真实宿主验收（UNTESTED）

备份存档后先完成真实构建：
`python tools/build_gate.py --gradle wrapper --require-clean-source --receipt D:/SkyLynTests/ar3-05-build.json`

运行原最小夹具，再按AR3-00的同种子基线流程进行单Actor自然生存：
```
python tools/playability_suite.py --template "D:/NeoForgeServer" --output "D:/SkyLynTests/AR3-05-N1" --actor-counts 1 --require-clean-source --ticks 24000 --seed 7142026 --repeats 2 --execute-disposable-worlds
```
路径替换为本机实际路径，使用合法独立模板与全新输出。对照AR3-04相同条件，后续4/16 Actor复测。以下为人工原生验收规范，不代表本轮已经执行。

| 场景 | 实际判据 |
|---|---|
| P01 | 普通探索时，已有合法可执行生产配方能被发现；原任务只在安全边界让位，专门探索不改变 |
| P02 | 已建工作台的空手Actor/持材料Actor真实取得工具、石材、熔炉；资源及工具合法 |
| P03 | 同一炉子批次WAITING到due后真实检查；尚未就绪不记产出，READY后真正取出且库存增量一致 |
| P04 | 真实装料扣除原料/燃料，炉子等待后收取，恢复同一生产计划的下一步，拒绝错误批次/重复成果 |
| P05 | 撤权、炉子更换、失效规则、库存满、真实未就绪、污染及未知效果负例；不重复原料或凭空产物 |
| P06 | 实际工作台、木镐/石镐、圆石、熔炉、铁锭等连续成果，独立核对原生库存和世界状态 |
| P07 | 单Actor及4/16规模真实产出、空闲、移动、主线程和顾问成本；不得以降低SCOUT或增加日志作为成功证明 |

使用原evidence.zip、playability.json及recovery_audit.py检查实际结果，不能仅凭L3_HEAT_PLAN_ADVANCED标签确认产量。记录有用工作机会及熔炼等待成本。
