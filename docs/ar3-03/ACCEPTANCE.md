# AR3-03 验收（真实宿主场景全部UNTESTED）

先用本地实际JDK21/Gradle/NeoForge环境构建：
`python tools/build_gate.py --gradle wrapper --require-clean-source --receipt D:/SkyLynTests/ar3-03-build.json`
再运行原minimal_suite.py最小夹具，随后以相同seed/初态对照AR3-02：
```
python tools/playability_suite.py --template "D:/NeoForgeServer" --output "D:/SkyLynTests/AR3-03-N1" --actor-counts 1 --require-clean-source --ticks 24000 --seed 7142026 --repeats 2 --execute-disposable-worlds
```
使用实际输出的evidence.zip、playability.json及recovery_audit.py；不覆盖原存档。以下为人工原生验收场景，不是已执行的自动宿主测试：
| 场景 | 实际判据 |
|---|---|
| P01 | 原树/物资来源失效后，使用同类当前合法来源，保留原使命，实际库存变化 |
| P02 | 原计划后续工作台暂不可用，先完成已合法验证的前置操作；没有工作台时不得执行其配方 |
| P03 | 部分原料真正取得，剩余需要减少，不凭计划补足，不重复记功 |
| P04 | 威胁中断后实际重核库存、来源及规则；原使命仍有效才恢复；撤权/未知效果不执行 |
| P05 | 到已知工作站、建设/交付点的多段接近保持原任务，实际完成操作而非只走路 |
| P06 | 工作台或工具独立取得后，过时的前置需求解除，使用现有真实设施 |
| P07 | 单Actor空手真实生产、4/16规模实际产出及CPU/空闲/移动对照；合法探索不退化 |

不以L3_PLAN_ADVANCED/PARTIAL数量、成功移动或离线测试数作为能力通过证据。
