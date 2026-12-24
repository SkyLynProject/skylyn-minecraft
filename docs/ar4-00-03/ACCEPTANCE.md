# AR4-00～03 验收（真实宿主均UNTESTED）

升级前备份世界，使用实际JDK21/Gradle/NeoForge匹配环境完成：
```
python tools/build_gate.py --gradle wrapper --require-clean-source --receipt D:/SkyLynTests/AR4-03-build.json
python tools/minimal_suite.py --template "D:/NeoForgeServer" --output "D:/SkyLynTests/AR4-03-minimal" --scenario all
python tools/playability_suite.py --template "D:/NeoForgeServer" --output "D:/SkyLynTests/AR4-03-N1" --actor-counts 1 --require-clean-source --ticks 24000 --seed 7142026 --repeats 2
```
后两条为默认预检，核对计划后追加 --execute-disposable-worlds 才运行；路径替换为本机真实目录，独立空输出及世界，勿覆盖真实存档。先单actor保护基础能力，再4/16；同条件重放AR3-07def，保留AR3-06历史能力参考。A/A估计波动后才设门槛；两次重复为探索性方案。
```
python tools/ar4_collective_audit.py debug.log
```
该命令也可分析measurement.log，但仍只输出标签诊断，不代替playability和raw effect/stock证据。

| 场景 | 原生验收标准 |
|---|---|
| K01 | A实际发现资源，B可通过共同记录提出合法工作而非完整重复调查；实际物资回收及来源核对 |
| K02 | 保存后重启，地图/调查/路线历史仍在，真实资源变化、站位失效、撤权、异组或世界不串用；历史不等于当前 |
| K03 | schema 1/2迁移、schema 3真实读写，坏CRC/写入失败保留原件、超限、安全回退 |
| S01 | FULL 16人存在信息缺口时独立+依赖普通调查并发准入最多4，不抢占在执行者；其余成员有具体合法工作时优先进行 |
| S02 | 到达并有样本后登记sector，短期不重复调查；必要复核和被动感知仍可开展；失败接近不登记成功 |
| S03 | 无信息缺口且观测充分时可不派普通探索；专门EXPLORATION不被普通生产配额误限 |
| P01 | 至少一名有木镐或石镐的成员基于实际缺口生产备用工具，保留自己需要的工具 |
| P02 | 实际合法general仓库存入、预约、另一成员领取与能力改善；不双算能力、不过量制造、无虚构转移 |
| P03 | 工具损坏/特殊组件、仓库满/不合法、竞争、撤权、失败、缺材料、超时；保留旧自给及真实工作 |
| E01 | 1/4/16空手发展、木材/清障/工具/设施/矿道/道路等AR3能力不退化；以实际有效产出和actor-time比较 |
| E02 | 区分真正调查、目的地交通、必要复核、重复无效动作；报告受益人数、实际后续工作效果及节省成本；重复采样/日志不算赋能 |

现有夹具与运行工具可用于回归与证据收集；K01～P03需真实专用场景/人工对账，并未全部新增自动宿主夹具。本轮离线核心/工具通过不等于上述验收通过。测量字段缺失记UNMEASURED，不将历史日志的缺测当0。完整原生构建/授权/效果门与实机数据先于发布。
