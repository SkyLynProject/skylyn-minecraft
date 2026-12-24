# 联合修复原生验收（均UNTESTED）
备份世界后，先在本机实际JDK21/Gradle/NeoForge环境编译：
```
python tools/build_gate.py --gradle wrapper --require-clean-source --receipt D:/SkyLynTests/ar3-07abc-build.json
```
再运行现有minimal_suite.py 最小夹具，随后用与AR3-06相同环境/种子独立运行：
```
python tools/playability_suite.py --template "D:/NeoForgeServer" --output "D:/SkyLynTests/AR3-07abc-N1" --actor-counts 1 --require-clean-source --ticks 24000 --seed 7142026 --repeats 2 --execute-disposable-worlds
```
路径替换为本机实际路径，模板必须合法且输出为新目录；单Actor后复测4/16。同条件AR3-06对照保留完整失败日志。以下为真实原生验收要求，不是已执行的自动场景。

| ID | 真实判据 |
|---|---|
| A01 | 已恢复短树能力不退化，树叶、侧方泥土受阻时真实清障/换位并继续，保护/未知效果负例 |
| A02 | 同一实体合法接近、实际取出与库存增量；瞬时遮挡、无路、重复、库存满、改位置、撤权 |
| A03 | 实际头部自然性、每分钟主动转头、原地空转、视觉/声音/可用资源发现；仍不泄漏隐藏信息 |
| B01 | 地表只有泥土/草地，无裸石时真实选择入口，逐级开挖，空气不算挖掘，实际站位可通行 |
| B02 | 裸露石面旧矿道能力不退化；进入实际岩层时真实石材掉落和库存获得 |
| B03 | 厚土、液体、落沙、黑暗、不可用退路、保护地块、未决效果；不得自动重放 |
| C01 | 真实通行与规划设施冲突时，仅释放已核实未建空位；不可移动实际已建/未决设施 |
| C02 | 现有箱子/熔炉可用时，携带者实际建设；非携带者减少重复生产，合法任务不能因此永久停滞 |
| E01 | 1/4/16空手实际木材→工具→设施→石材/熔炼等成果，行动成本、空闲、移动、CPU及旧能力回归 |

优先核实地表无石条件下是否实际取得石材，不以矿道项目创建/土块移除计矿物产量。保留build-receipt、evidence.zip、playability.json、实际日志。07d住宅/火把/道路/矿洞维护和07e/07f仍待开发或实机。
