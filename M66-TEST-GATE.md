# M66 整合开发阶段验收门（留待集中实机测试）

目前不要求逐轮实机测试。此文将来供统一验证使用。

## 构建门（尚未执行）

Minecraft 1.21.1，NeoForge 21.1.200 基线，用户之前环境曾报告 21.1.252；JDK 21 + Gradle 8.12.1。使用与实际服务器匹配的构建环境。
```powershell
powershell -ExecutionPolicy Bypass -File .\build-host.ps1
```
要求 BUILD GATE PASSED，单一正确 JAR（0.1.0-alpha.66.0），记录 SHA256，客户端/服务端一致。保留旧存档及旧 JAR，禁止在生产存档直接试错。

## 一次召唤，不使用逐项行为指令

```
/skylyn spawn_survival 4
```
另开同种子、同坐标、同设置的世界：
```
/skylyn spawn_survival 16
```

观察至少多个昼夜或直到记录两轮完整播种—生长—实际收获—再播种。天然水/种子缺失、作物生长随机、路径复杂及敌对威胁应作为独立负样本。记录健康、饥饿、库存和真实箱子内容，不能仅凭动画、任务状态或日志宣称自给自足。

可独立验证局部托管（不需要逐个命令）：
```
/skylyn spawn_survival 4 production
/skylyn spawn_survival 4 food
```
不同组应使用独立区域/测试世界，以防互相干扰。默认 full；其他范围 logistics、exploration、guard。food 只在授权需要下生产，探索仅是任务内必要条件；不能宣称无水荒漠一定会形成农场。

## 实际效果检查

| 门 | 此前已知问题与成功证据 |
|---|---|
| L0 规则 | L0_DEPENDENCY 连续提出具体来源/物品第一步；使用真实配方、真实正确工具，不凭空增加物资；修改受支持的原生配方后仍需真实匹配。 |
| 持续任务 | 同一 mission 多个不同 task，MISSION_PROGRESS 只有实际效果可计量；失败保留原因、不因危机替换组织目标。 |
| 采集与拾取 | 砍树、挖矿后真实实体掉落、实际库存增加；拾取非食物；所有者受限掉落保持不动。 |
| 仓储 | STOCK_RESERVED 与真实取出数量及 STOCK_DELTA 一致；同一个来源不得重复认领；过期库存先观察。 |
| 农业 | 天然短草真实收集种子，锄损耗、消耗种子、真实耕地、水与光、原生成熟；PLOT_RENEWED 至少两轮，实际小麦合成实际食物，营养/库存增加。 |
| 路灯 | 实际通行轨迹上的合法铺路、合适暗处照明，农田不被踩踏或铺平，不阻塞玩家通道。 |
| 语境 | 靠近人类建造区域或村庄：只记录线索与保护，不抢箱或挪用未授权设施。疑似洞穴不能凭假设穿墙挖掘。 |
| 人机协同 | 召唤玩家可空手开自己组已确认单箱，读取/拿取真实物资；打开时暂停交易，关闭后重新观察并补货。非授权玩家交互、破/放不绕过保护。 |
| 性能 | 比较 1/4/16 同种子同 tick 长度，SKYLYN_PERF、路径与任务通量，CPU/内存/TPS/FPS 实际测量；降低等待不能通过冒险、越权或虚假日志实现。 |

## 独立服务端验收

两套安装好并接受 EULA 的可丢弃服务器，真实 Minecraft Tick 预算建议 24000–72000（作物自然成熟可能更久）。脚本仅控制启动、实验区、一次召唤、证据收集、停止，不下发行为指令：

```powershell
python tools/server_research.py --server-dir "D:\SkyLyn-4" --disposable-test-world --actors 4 --profile full --ticks 24000
python tools/server_research.py --server-dir "D:\SkyLyn-16" --disposable-test-world --actors 16 --profile full --ticks 24000
```

输出 manifest.json / server.log / summary.json；通过脚本退出码只表示预定运行窗口完成，不代表功能已达到。人工共享箱测试需由该组实际召唤者在客户端执行，console 组没有玩家联络身份。最新版日志与真实存档证据一起保存，负样本同样重要。
