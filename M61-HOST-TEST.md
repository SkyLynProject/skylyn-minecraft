# M61 实机验收（不用逐次下达行为指令）

Minecraft 1.21.1 / NeoForge，JDK 21，Gradle 8.12.1。先在独立测试世界做，保留旧世界/旧版 JAR。使用源码的 `build-host.ps1` 构建，确认输出 BUILD GATE PASSED 及 0.1.0-alpha.61.0。同一版本的客户端与服务端；只保留一个 SkyLyn JAR。

```powershell
powershell -ExecutionPolicy Bypass -File .\build-host.ps1
```

同一种子、相同起点，先 4，再另一个世界 16：

```
/skylyn spawn_survival 4
```

不执行 gather、produce、deposit 等单项控制命令。建议 6000–12000 游戏刻，避免暂停菜单影响性能窗口。观察以下事实：

| 验收 | 操作及证据 |
|---|---|
| 任务持续 | MISSION_ASSIGNED 至 MISSION_PROGRESS 是否相同 mission ID 出现不同 task ID；采集/拾取/交付跨多个动作。TASK_BLOCKED 不等于 mission 已结束。 |
| 回收非食物 | 在合法未保护范围内、BOT 能看到和走到的位置，观察自然矿物和木材掉落；也可放出无 Owner/拾取锁的普通物品测试。OPPORTUNITY_OBSERVED → PICKUP → EFFECT_OBSERVED，并观察实体消失和库存实际增长。处于玩家所有权限制的物品不作为成功必需条件。 |
| 实际仓储 | 观察组登记 materials/food/minerals 箱子；实际打开对应箱子核对内容，不给机器人下单个存储指令。STOCK_DELTA 正数与箱内增量相符；取出负数与真实减量相符。必要个人储备保留；空仓、满箱、不可达分别记录。 |
| 继续工作 | 完成一箱物资后，继续观察重新分派、工具生产、挖矿、探索和防卫。若停顿，记录 MISSION_PROGRESS、MISSION_PAUSED、BLOCKED、ASSIST_REQUEST、L1_REVIEW_REQUIRED 和当前 pos。没有合法可达目标时允许警戒，不能承诺始终移动。 |
| 规模与保护 | 4/16 组分别检查一组同角色设施数、相同掉落未重复领取、同箱短事务排他；验证附近真实玩家编辑/专属掉落不被窃取。比较 SKYLYN_PERF、路径日志和实际游戏刻。 |
| 动作 | 回归 M60c 动画、移动速度、矿击、拿物品、拾取/战斗/存取。实物与日志是行为证据，客户端动作只是呈现。 |

独立服务端自动测试（两个已经安装并接受 EULA 的独立服务器目录）：

```powershell
python tools/server_research.py --server-dir "D:\SkyLyn-4" --disposable-test-world --actors 4 --ticks 6000
python tools/server_research.py --server-dir "D:\SkyLyn-16" --disposable-test-world --actors 16 --ticks 6000
```

脚本只负责初始化、批量召唤、记录和关闭，不替 L1/L2/L3 下达任务。输出 manifest.json、server.log、summary.json。若观察发呆，请发 latest.log；动画异常另发 debug.log；构建失败请发 build-host.log。保留失败样本，不删除空闲时段。
