# AR3-06 真实宿主验收（UNTESTED）

备份世界后完成实际构建：
`python tools/build_gate.py --gradle wrapper --require-clean-source --receipt D:/SkyLynTests/ar3-06-build.json`
先运行原最小夹具，再按同种子/规则/机器预算独立对照AR3-05。示例：
```
python tools/playability_suite.py --template "D:/NeoForgeServer" --output "D:/SkyLynTests/AR3-06-N4" --actor-counts 4 --require-clean-source --ticks 24000 --seed 7142026 --repeats 2 --execute-disposable-worlds
```
路径替换为本机真实路径，使用独立全新世界；再测1/16。以下为人工/原生验收规格，非本轮执行结果：

| 场景 | 验收要求 |
|---|---|
| S01 | 建造者已有部分材料，正确绝对目标和缺口；真实存入/取出/建筑扣除分别验证 |
| S02 | 多轮同一使命材料需求，仅匹配实际领取后续开；异成员/异仓库/重复效果/过期/竞争负例 |
| S03 | 多格道路/庇护所真实建设连续性、返回建设点与真实方块/库存，入口工作台可用 |
| S04 | 多树桩/多树苗轮转、真实再植/生长/再次采集；不能只统计日志 |
| S05 | 铁桶持有/装备切换与当前农业门槛，真实水源、耕种、收割及再生 |
| S06 | 多成员中合格成员规划、执行实际矿道，后续项目不得破坏已开挖空间；流体、照明、落沙、安全退路负例 |
| S07 | 1/4/16空手自然生存，实际旧能力及产出、空闲/移动、CPU和tick成本对照 |
| S08 | 撤权、威胁、安全中断、未知原生效果、真实服务器重启等负例；未持久化记录不得冒充当前 |

保留evidence.zip、playability.json、真实服务端日志、版本/构建身份及独立世界证据。实际建筑功能与可持续生存需要单独确认，不能以工程待办数、移动距离或测试计数替代。
