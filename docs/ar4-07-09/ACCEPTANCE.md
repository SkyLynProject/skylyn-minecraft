# AR4-07～09 实机验收（本轮均UNTESTED）
升级前备份世界及组织存档。实际JDK21和NeoForge环境：
```
python tools/build_gate.py --gradle wrapper --require-clean-source --receipt D:/SkyLynTests/AR4-09-build.json
python tools/minimal_suite.py --template "D:/NeoForgeServer" --output "D:/SkyLynTests/AR4-09-minimal" --scenario all
python tools/playability_suite.py --template "D:/NeoForgeServer" --output "D:/SkyLynTests/AR4-09-N1" --actor-counts 1 --require-clean-source --ticks 24000 --seed 7142026 --repeats 2
```
后两条默认预检；核对隔离世界后追加--execute-disposable-worlds。路径按本机设置；之后测试4、16。保持原始环境、模组和授权，同条件重放AR4-06与AR3-07def，先A/A测自然波动，再冻结比较界限；两次重复仅探索性。
```
python tools/ar4_collective_audit.py debug.log
```
保存实际raw state/effect、原生构建收据、任务和日志。下列场景需要实际运行，尚未新增全部专用原生夹具：
| 场景 | 验收 |
|---|---|
| E01 | 同目的/端点两次实际样本后其他成员利用排序；安全/权限/旧优先级保持、无有效经验不降分 |
| E02 | 失败、撤权、未知、时效、跨组、不同端点均不产生不合法经验泛化 |
| E03 | 实际工程行动时间、不同道路使用者、过路次数；与配对环境比较真实耗时，不把过路数算收益 |
| A01 | 真实建设形成对应资产，已确认部分和未施工部分分离 |
| A02 | schema3迁移、schema4读写及CRC，重启后历史不可直接认领、施工、领取库存 |
| A03 | 旧矿道/基地/道路局部复核并利用；变化、遮挡、未知和撤权保持保守；不覆盖玩家新设施 |
| A04 | 已观察变化的历史灯位在现有合法照明计划中可被考虑，真实扣除与放置证据 |
| R01 | 伐木、掉落回收、工具供应、矿道通行、标准设施、共享地图及探索治理不退化 |

AR4-10应以原生验收优先，不再把源码候选或核心通过当作真实组织效率提升。新增实验参数需校准，自动维修和通用经验扩展仍为明确未完成能力。
