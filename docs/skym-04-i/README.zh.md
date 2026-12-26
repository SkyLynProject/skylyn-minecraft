# SKYM-04-I：玩家授权 Move S0 实现候选

状态：**实现候选**。I1/I2 代码与本地 fixture 已落地；I3 **BLOCKED_ENVIRONMENT**，
未执行真实双认证玩家客户端验收，不宣称玩家授权 S0 实机通过。

基线：已验收 [SKYM-04-D 设计](../skym-04-d/PLAYER-AUTHORIZED-MOVE-S0.zh.md)
（D1–D7 通过）和 Minecraft master `ebb550ca87bbe5bb3513d9b6977193503091066c`。
本工作树分支 `agent/skym-04-i-player-s0`，未合并、未推送。未修改 VERA 或主树。

## 1. 已实现范围

### 1.1 可信入口与授权

- 原 `/skylyn` 根仍要求 permission 2；原 `/skylyn move`、`/skylyn stop` 和
  `move_status` 保留。新增管理命令只在原 permission-2 根下：
  - `/skylyn move_grant <player> <actor>`；
  - `/skylyn move_revoke <actor>`；
  - `/skylyn move_op <operation-uuid>`（管理员查询保留中的操作）。
- 普通玩家入口是独立 `/skylyn_player`，仅要求调用源实体是 `ServerPlayer`，不降低
  `/skylyn` 权限。它只提供：
  - `/skylyn_player move <actor> <target>`；
  - `/skylyn_player move_status <operation-uuid>`。
  普通玩家路径没有 grant 命令，不能给自己授予 Actor 控制权。没有新增 GUI、赞助者
  委托或持久身份体系。
  vanilla 的 `EntityArgument.entity()` 对无 permission-2 玩家不允许 `@e` selector；
  后续 PC 驱动应把 Actor 的 UUID 直接作为 `<actor>` 参数（不要用模拟 OP 绕过）。
- [PlayerMoveAuthority.java](../../neoforge-1.21.1/src/main/java/skylyn/minecraft/host/PlayerMoveAuthority.java)
  是服务器生命周期内的纯内存 grant registry。grant 键为 `(actor UUID, online
  authenticated player UUID, generation)`；同 Actor 同时只有一个 controller；
  同 Actor/player 重发不刷新也复用当前代次，其他玩家不能抢占当前 grant。
- 撤销删除当前 grant，但保留该 Actor 的 generation high-water。撤销后即使重授权给
  原玩家也得到更大的 generation；旧 grant 不能通过 `revokeIfCurrent` 误删新 grant。
  `clear()` 仅在 server stopping 边界调用，新服务器生命周期重新建 registry。
- `move_grant` 要求在线模式（`server.usesAuthentication()`）、在线的真实玩家参数和
  活的已加载 Actor；`PlayerLoggedOutEvent` 撤销该玩家所有当前 grant 并立即终止
  其玩家 Move job。即使漏掉事件，tick 的当前在线检查也会 fail-closed。

### 1.2 玩家 Move 接纳与在途复检

- `MoveSession.acceptPlayerMove` 是独立玩家入口实际使用的接纳方法，返回
  `accepted(operationId)` 或带原因的 `refused`。只有 job 真正创建成功才有成功回执
  和 operation ID；拒绝不清旧状态、不创建 job、不产生新 operation。
- 接纳要求当前 grant、认证/在线、玩家与 Actor 同维度、Actor live、目标已加载且在
  原有 32 格水平/8 格垂直范围内、`admitted` 边界内，以及 Actor 没有其他 SkyLyn
  控制/job。`playerMoveIdle` 在既有 `busy`（settlement、maintenance、Move、pickup、
  mining、production、gather、smelt、toolGoal、combat）之外还检查 guard 与 team
  成员资格和 `autonomous`。
- 玩家路径不调用 `stopTasks`、不替换既有 job。活动 job 的重复玩家请求直接拒绝。
- 每个带玩家来源的 job 在 tick 中依次检查：`live(j)` → 当前 grant/代次、服务器认证、
  玩家在线 → deadline → 其余既有边界/到达/驱动逻辑。grant 撤销、logout、认证失效
  或缺席玩家都会在到达判定和下一次 `drive` 之前结束 job，结果为
  `AUTHORITY_REVOKED`，不产生 `ARRIVED`；撤权同一 tick 优先于到达。已发生的位移
  不回滚，也不声称原生立刻停止或原生取消；结束只停止本 session 后续主动驱动。
- `live(j)` 失败且 Actor 死亡/删除时清当前 grant 并以既有非 ARRIVED 结果结束并记录
  `ACTOR_UNAVAILABLE` cause。Actor 仅换维度且仍存活时不清 grant；旧 job 的固定
  `job.level` 失败，不会被改写为新 job。

### 1.3 Operation ID、查询权限与保留

- job 的 operation ID 直接取该 job 的 `CapabilityProcess.snapshot().id()`，不新增另一
  套随机身份；引用 `CapabilityProcess` 本身不重写、也不把它的 State 直接暴露为
  Applied。成功接纳日志为 `SKYLYN_MOVE_ACCEPT`，玩家 job 的 `SKYLYN_MOVE` 结束日志
  追加 `operation=... source=player generation=... cause=...`；旧 operator/内部 job
  的原字段与行为不变。grant、显式 revoke、logout 另写 `SKYLYN_MOVE_GRANT` /
  `SKYLYN_MOVE_GRANT_REVOKED` 审计日志。
- [MoveOperationHistory.java](../../neoforge-1.21.1/src/main/java/skylyn/minecraft/host/MoveOperationHistory.java)
  是服务器生命周期内纯内存、有界的玩家命令 Move 记录。每 Actor 最多保留 8 条，
  全局最多 128 条；淘汰最旧的已结束记录，活动记录不淘汰。没有 TTL、NBT、文件、
  SavedData 或跨重启恢复。
- 普通玩家 `move_status` 只按当前认证 `ServerPlayer` 的 UUID 与该 operation 的
  `source player UUID` 比较；不需要 grant 当前仍有效。他人 UUID、未知 UUID、已淘汰、
  重启后的同一结果都是 `Move operation NOT_RETAINED`，不区分存在与否。普通玩家不能
  借此获得他人的存在/状态信息。只有 permission-2 的 `/skylyn move_op` 可查询任意保留
  中的玩家操作；未知结果也是管理员侧的 not found/not retained。
- 终态不可被后续 job 或重授权改写；旧 op 的 `ARRIVED` / `STOPPED` /
  `AUTHORITY_REVOKED` 等保留至淘汰或服务器的内存随 stopping 清空。查询不授予、
  不延长、不恢复 grant。

## 2. 改动面

- 新增 `PlayerMoveAuthority.java`、`MoveOperationHistory.java`、本说明和
  `tools/test_skym_04_player_move_authorization.py`。
- [MoveSession.java](../../neoforge-1.21.1/src/main/java/skylyn/minecraft/host/MoveSession.java)
  增加玩家接纳、逐 tick 当前授权检查、operation 关联、终态写入和查询 facade；
  `assign` 仍是 void，旧 operator 路径（包括 P-1a 的未检查 `start` 返回值风险）没有
  被本切片修复。
- [SkyLynMod.java](../../neoforge-1.21.1/src/main/java/skylyn/minecraft/host/SkyLynMod.java)
  增加 grant/revoke/op 管理命令、独立玩家命令、logout 事件与生命周期内 registry
  建立/清空。[GuardSession.java](../../neoforge-1.21.1/src/main/java/skylyn/minecraft/host/GuardSession.java)
  与 [TeamSession.java](../../neoforge-1.21.1/src/main/java/skylyn/minecraft/host/TeamSession.java)
  只增加只读占用查询供玩家入口判断。
- [build_gate.py](../../tools/build_gate.py) 将两个新 host 类加入 JAR 身份必需类。
  版本字符串仍为 `0.4.0-alpha.28`，未改 operator 基线或 SKYM-01/02/03-V 证据。

## 3. 本地验证

运行：

```text
python tools/build_gate.py --offline
```

结果（本次工作树）：Core 182/182；Python 190/190（原 185 + 新增 5 项）；
host `clean build`、JAR identity PASS。`Host runtime/autonomy gates remain pending.`

新增 `tools/test_skym_04_player_move_authorization.py` 的本地 fixture 直接编译执行真实
`PlayerMoveAuthority`/`MoveOperationHistory`，覆盖：代次递增与 ABA、旧 grant 不能撤销
新 grant、logout 清理、操作 UUID 的 owner/admin 访问差异、未知/他人/淘汰结果一致、
终态不可覆盖、每 Actor 与全局有界淘汰；并以源码契约检查独立命令、不调用
`stopTasks`、grant 校验先于实际入队以及 tick 授权复检先于 deadline/arrival/drive。
这些是本地模型/源码契约证据，**不是** Minecraft server/client 行为证据。

## 4. I3 与未验证边界

**BLOCKED_ENVIRONMENT**：本会话环境没有两台独立真实认证 Minecraft 客户端及两个真实
在线账号可供操作；因此没有运行 PC1–PC7（也无 PC8–PC11），也没有用离线账号、模拟
玩家、OP 或 console 冒充。尚不能声称：

- 真实玩家命令被服务器接受且 Actor 发生独立观察到的实际位移；
- 另一真实玩家即使知道 UUID 也被查询隔离且不能读状态；
- 真正网络断线/重登后的 `AUTHORITY_REVOKED` / no-revive；
- 同世界 server restart 后旧 op `NOT_RETAINED`、旧 `move_status` IDLE；
- operator 基线在新构建上的真实服务器回归。

下一步需要 lead 提供合规的双认证客户端环境，按已验收设计 §9 的 PC1–PC7 执行并保留
原始客户端/服务器日志与独立原版观察；在这些证据出现前，SKYM-04-I 为
**实现候选，I3 BLOCKED_ENVIRONMENT**。没有新的真实 Host、玩家授权或 C2 验收结论。
