# AR3-04 实际验收（全部UNTESTED）

先备份真实世界及skylyn-organization.bin。完整构建：
`python tools/build_gate.py --gradle wrapper --require-clean-source --receipt D:/SkyLynTests/ar3-04-build.json`

原最小夹具回归后，在独立世界运行：
```
python tools/playability_suite.py --template "D:/NeoForgeServer" --output "D:/SkyLynTests/AR3-04-N4" --actor-counts 4 --require-clean-source --ticks 24000 --seed 7142026 --repeats 2 --execute-disposable-worlds
```
另做1/16成员规模及AR3-03同条件对照。以上命令路径需替换为本机实际路径；仅使用合法模板、全新输出，不覆盖真实世界。如下为人工/真实宿主验证规范，并非本轮新增已执行自动测试：

| 场景 | 验收要求 |
|---|---|
| OA01 | 36格背包、实际装备、工具损耗、特殊组件逐项与native状态对账，数量不能重复 |
| OA02 | 两成员分别持有材料与工具，双方OA可读；装备/必要保留不被当作可调配资源 |
| OA03 | 真实采集、制作、领取、装备切换、工具损坏、死亡后更新，旧估计失效 |
| OA04 | 同组可查、异组/撤权/旧代次不可查当前事实；历史不得成为当前物资 |
| OA05 | 从旧schema 1读取并写schema 2，正常关闭、重启后保留历史，重新授权并真实重观；实际背包由native存档加载而非OA |
| OA06 | 腐坏文件、超限、写入失败时保留原文件；不得恢复旧claim或产生库存 |
| OA07 | 真实跨成员仓库交付、任务推进与旧能力回归，核对actual/transferable/reserved分别成立 |
| OA08 | 4/16成员CPU、tick、日志、存档体积、采样滞后和产出对照 |

不因OA字段更多、日志数量或核心测试通过就宣布游戏行为改善。组件序列化完整性、真实装备/库存更新、持久化恢复和跨成员协作均待验证。
