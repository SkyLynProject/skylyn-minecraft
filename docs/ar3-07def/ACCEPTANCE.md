# AR3-07f 实机验收操作方案（本轮原生场景均UNTESTED）

先备份世界，使用实际JDK21、Gradle8.10.2、匹配NeoForge环境，在本版本Git根目录：
```
python tools/build_gate.py --gradle wrapper --require-clean-source --receipt D:/SkyLynTests/ar3-07def-build.json
python tools/minimal_suite.py --template "D:/NeoForgeServer" --output "D:/SkyLynTests/AR3-07def-minimal" --scenario all
python tools/playability_suite.py --template "D:/NeoForgeServer" --output "D:/SkyLynTests/AR3-07def-N1" --actor-counts 1 --require-clean-source --ticks 24000 --seed 7142026 --repeats 2
```
后两条默认预检，核对计划后追加 `--execute-disposable-worlds` 才实际执行。路径换为本机实际路径；独立空输出/全新世界，禁止覆盖用户真实存档。单Actor定位基本能力问题后，按相同设置测试4、16。
每次保留build-receipt、suite结果、evidence.zip、measurement.log、manifest及playability.json。对实际运行目录：
```
python tools/ar3_engineering_audit.py --run-dir <实际运行目录>
python tools/recovery_audit.py --run-dir <实际运行目录>
```
旧普通日志仅诊断：`python tools/ar3_engineering_audit.py --historical-log debug.log`。

## 核心场景
| ID | 实际验收 |
|---|---|
| D01 | 无裸露岩石且有泥土：真实下降开挖、石材取得、保留通行和支撑，不以土块当矿物 |
| D02 | 仅木材可用时独立庇护所或工作庇护所，真实木板扣除，屋顶/入口/内部空间当前可用；开放入口不认定防怪成功 |
| D03 | 火把原生制造和实际放置，核对当前光照；无合法站位、被撤权、原生取消/未知效果负例 |
| D04 | 道路真实圆石扣除及方块变化、前后实际路线耗时，服务路保护、历史格不自动覆盖 |
| D05 | 矿道支撑变化、流体、落沙、黑暗、退路阻塞时停止安全推进；自动修复尚无 |
| E01 | 同目标重复失败与200tick暂缓、真实进展清除、其他合法目标/成员不受影响 |
| E02 | 同条件复核伐木完整度、拾取率、木器/石器/熔炉和实际采集，观测真实无效移动、空闲、使命转移、计算成本 |
| F01 | 合格原生任务效果+状态窗口、OA槽位与实际库存、工程/矿道状态、缺测与重复负例 |
| F02 | 双基线：07abc最近源码、AR3-06实机参考，以及AR3-00累计对照；历史原始普通日志只能做诊断，全部正式对照需同条件重放 |

各待测版本使用自己的版本匹配分析器，比较共同定义指标；先A/A估计波动，再A/B、B/A。两次重复是探索性方案，非统计充分性结论。硬授权和效果违例不可被性能抵消；缺少原生机会/记录不是能力PASS或FAIL。阈值需事先校准。完整房屋安全、自动夜间入住、矿道维护、道路经济收益的验收仍需额外专用原生夹具及人工确认。
