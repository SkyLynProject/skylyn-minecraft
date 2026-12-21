# 历史档案、重启恢复及验收

## 文件与边界

`OrganizationArchive` / `OrganizationCheckpoint` 在现有世界目录写入 `skylyn-organization.bin`，不覆盖 `skylyn-world-memory.bin` 或 Actor NBT。按 group UUID、sponsor UUID、dimension、profile、anchor、radius 检查恢复身份；不序列化运行中的 native 对象、lease、Intent 或资源 claim。当前 128 组、每组最多4096稳定任务及4096依赖历史，档案总量8MiB。超限拒绝新记录/恢复，不静默删除历史。容量和1200 tick周期为实验参数。普通组（具备 sponsor）进入档案，研究组及无 sponsor 组不写入。

owner-thread 采集不可变快照，单独 IO writer 编码并进行同目录临时文件、文件 force、CRC、版本检查和原子替换。错误保留旧档案；加载损坏时不自动重建覆盖，依赖该档案的 sponsor 组新 grant 拒绝，无 sponsor 运行路径不由此整体停机。周期性落盘异步；正常关服等待已有 IO 再完成最后写入。磁盘阻塞时关服可能等待；未验证性能。不是逐操作 durable WAL：异常断电可能丢失最后检查点以后变化，Minecraft chunk/entity/NBT 与档案不具备原子跨文件提交。历史时间晚于当前世界 tick 拒绝恢复以减少回档错配，但不能检测所有存档分支/复制/相同 tick 回档。旧版本没有组织档案时仅能使用原实体历史恢复，无法凭空补回此前 Task ID。CRC 防损坏，不是防恶意改档认证。

## 真实宿主验收计划

建议先构建 AR2-06，完成 CX0/CX4/CX5 前置回归；再以一次性、有 sponsor 的正常生存组实验。CX 研究组默认不持久化；不能用 CX0 直接验证组恢复。保留同一世界目录，备份真实存档及日志。通过已有 `/skylyn spawn_survival 1 full 64` 初始化（实际玩家命令源）；在任务建立后停止/重启服务器；确认 Actor 未自动开始旧工作；原召唤者以原恢复手势空手潜行右键，再检查新 generation/epoch、原 radius、历史 Task 和依赖。对于旧已接受工作台，原 sponsor 在重新授权后、实际观察及交互范围内，可使用具有命令权限的：
```
/skylyn reconcile_table <actor>
```
当前仅支持实际空的 UNCERTAIN site 或原 ACCEPTED 历史位置上的现存工作台；不自动解封未知非空位置。命令不是直接造物或操作旧任务。

| ID | 必须独立核验的实际结果 |
|---|---|
| LX-01 | 撤权后无旧 native 任务、无旧 claim、其他合法成员继续工作 |
| LX-02 | 原有 keep-inventory 复活的代次、期限、真实物品和装备；失败不重发 |
| LX-03 | 上车/下车与失去实体控制，停止独立执行且保留 Task；明确新授权 |
| LX-04 | 最后成员离开、同服务器重组，历史 Task 存在但旧预约无效 |
| LX-05 | 正常关服重启，原 radius、sponsor、Task ID、当前真实资源重新观察 |
| LX-06 | 运行中的持久快照/异常停止，ACTIVE 转 UNKNOWN/UNCERTAIN，旧效果不重放 |
| LX-07 | 档案损坏、旧世界回档、外部修改箱子/工作台，拒绝或重新对账 |
| LX-08 | 显式空位对账或新授权现存工作台，不补发原料，不伪造历史效果 |
| LX-09 | 旧成员领取部分物资后退出，新成员以真实背包/仓库继续，不继承旧数量 |
| LX-10 | CX0/CX4/CX5/RX 及普通玩法回归、主线程和实际成果对照 |

真实场景全部未运行；尚未实现真实故障注入及自动实机 runner。`OrganizationArchiveSmoke` 实际进行临时文件保存/读取/损坏拒绝测试、旧权限分离及新任务对账测试；不是 NBT/NeoForge 实机恢复。新增 `tools/lifecycle_evidence.py before.log after.log` 检查日志代次、撤权、历史恢复、是否声称无旧 claim、显式对账；异常断电时旧日志没有终止事件可能产生未闭合或重叠告警，必须结合真实进程边界解释，不把日志自洽当作 C2。保留其他阶段 analyzer。实际验收要求核对实体 NBT、实际仓库与方块、独立宿主观察、JAR hash 和原生版本。
