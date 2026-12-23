# AR2-02e：受控纵向场景 CX0

## 新入口（源码已接入，尚未运行）

使用 `SkyLynMod::spawnCx0` 与 `SettlementSession::grantCx0`，在 JVM 启动参数中显式启用 `-Dskylyn.research.cx0=true`。只有 permission level >=2 的命令源可以使用 `/skylyn cx0 <target>`。默认关闭。只用于一次性研究世界，非普通生存命令。

初始化：在已加载平坦区域，从命令源的位置生成一个真实 Actor，初始普通工作台 1（明确的实验资源，不是智能执行中生成）；目标与起点同高、距离2–8格、不是基地中心、真实空气/地面、无占用、有效土地授权。初始固定设施任务，其他发展政策不启用；不修改地形、不注入伪造观察、不直接调用旧放置命令、不替 Actor 执行移动或自动确认结果。实际候选、移动、原生准入及登记均走主自治路径。观察地图必须由现有真实感知建立；因此在不足证据时可能等待或失败，而非直接保证成功。

例如在一次性世界确认 (0,64,0) 和 (4,64,0) 的实际条件（地面 y=63，周围有足够通行空间，无人类保护、mobGriefing=true），操作者不要站在起始/目标格：

```
/skylyn version
/execute positioned 0 64 0 run skylyn cx0 4 64 0
```

不要在运行中使用物品注入、旧 `place_table` 或其他控制指令来帮助完成。建议先使用安全无敌对生物的平坦测试区；若遇到已检测到的威胁会尝试终止研究，旧 Actor 生存/威胁/物理机制仍存在，本阶段未完整验证其隔离。固定场景只允许当前目标的普通接近与放置；不授权额外获取、合成、垫脚或改址。若初始工作台丢失，不走普通空手获取流程。达到1200游戏 tick 的实验上限后撤销执行权（不删除 Actor 和真实世界结果），若成功接受则下一 tick 核对目标、实际背包及登记并撤销本场景执行权。超时与不匹配均保留证据。场景不建立可自动恢复为 FULL 的实体恢复身份。

## 证据

```
python tools/placement_evidence.py debug.log
python tools/facility_task_evidence.py debug.log
```

新增 ORG_TASK_CREATED / ORG_TASK_ATTACHED / INTENT_CONDITION / ORG_TASK_DETACHED / ORG_TASK_ACCEPTED / ORG_TASK_UNCERTAIN，CX0_INITIALIZED / CX0_FINAL_OBSERVATION / CX0_TIMEOUT / CX0_ABORTED。收据 v0.2.0 明确组织、使命、意图、执行租约及操作关联；旧 v0.1.0 日志仍可分析。日志审计区分无观察、缺结果、错误关联、确认未登记、实际下一 tick 观察匹配或不匹配。`OBSERVED_MATCH` 仅为日志中有限场景证据吻合，不是 C2 PASS。另以真实 Host 独立读取和目视/存档核验确认物品、方块、通行及授权；记录 JAR 哈希和实际 NeoForge 版本。不得用 Mock、日志自洽或语法解析替代真实验证。

## 受控测试与未完成门禁

- C1：`FacilityCommitmentSmoke` 通过稳定 Task、同需求重复、禁止不同固定目标、使命释放/新成员接续、成品条件满足与失效、通过实际核心 PlacementInteraction + Mock 收据验收、未登记不验收、迟到收据拒绝、重复效果拒绝、已接受存根保留、观察丢失后新 Task、不确定结果隔离。`PlacementInteractionSmoke` 继续使用升级后的身份契约。3 个 Python 新测试检查 v0.2 引用、旧版日志兼容、组织证据链。
- C2：所有真实场景仍 UNTESTED。首先完整编译与运行 AR2-02，然后正常 CX0 / 已在交互范围，再测试取消事件、撤权、外部目标或库存变化、迟到及重复任务。真实故障注入工具尚未编制，本轮仅建立正常初始化与下一 tick 观察入口；不能用普通路径成功代替 12 项矩阵。
- 既有工程 .200 编译依赖保持不变。当前没有可用 Gradle 或完整依赖，未生成 JAR。用户本地具备准确依赖后可以 `python tools/build_gate.py --gradle wrapper --offline` 验证。需要真实 CX0 门禁通过，才允许宣称工作台纵向闭环通过。无需现在重复16 Actor测试。
- CX1 / CX2 / 多成员及进一步玩法暂缓。AR2-03 可继续进行内部机制研究，但不扩大已通过实机的范围；优先补齐构建和 C2。
