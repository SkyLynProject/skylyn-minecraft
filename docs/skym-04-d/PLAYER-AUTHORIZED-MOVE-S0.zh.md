# SKYM-04-D：正式玩家授权 S0 最小实现设计

状态：**DESIGN_ONLY**。本轮只提交设计，不修改生产权限、命令、`MoveSession`、Actor 或测试
代码，不新建持久化/调度器/公共 Runtime，不自行合并。

日期：2026-12-26

- Minecraft 基线：`master` 已 ff 合入的 `fb49ae32d420396bc5ffbc18d847cf733007338c`
  （含 SKYM-03-D 设计及 SKYM-03-V 的 test-only oracle/tests），本设计分支
  `agent/skym-04-d-player-s0-design` 从该提交新建。
- 已验收输入：lead/6.2 已正式验收 SKYM-03-V（六场景、66 项独立审计、8 个 oracle unittest、
  16 个定向回归 PASS）；合入后的 master 即上述提交。operator-command baseline 的
  结论只作为已有证据，不在本设计中重跑或扩大。
- 规范依据：[CONTRACTS](../../../skylyn/CONTRACTS.md)、[INVARIANTS](../../../skylyn/INVARIANTS.md)、
  [SKY-02-D](../../../skylyn-sky04-d/docs/proposals/SKY-02-D-PRODUCTION-HOST-BOUNDARY.zh.md)、
  [SKY-03-D](../../../skylyn-sky04-d/docs/proposals/SKY-03-D-HOST-CONTRACT-GAPS.zh.md)、
  [SKY-04-D 双领域比较](../../../skylyn-sky04-d/docs/proposals/SKY-04-D-CROSS-DOMAIN-CONTRACT-COMPARISON.zh.md)。
  该比较的原稿 `a6a6aae` 在 SKYM-03-V 验收前写成；其当前增量 `0c4ffb94` 已用 §0/§10
  纳入 6.2 的 SKYM-03-V 验收事实，并保留原稿为历史。本文件是对该增量的 Minecraft
  一侧后续设计，不改写 SKY-04-D，也不冻结其中任何语义。
- 前序设计：[SKYM-03-D §3、§8](../skym-03-d/REAL-ACTOR-CLOSED-LOOP.zh.md)。

## 0. 结论摘要

1. 采用**独立玩家入口 + 显式操作者授予的内存 move 授权**，不把 `/skylyn` 根 permission 2
   放宽，也不把已有的 `Group.sponsor`/`RecoveryRecord.Identity` 当作 live grant。授权主体是
   当前在线、经服务端认证的玩家 UUID；资源主体是持久 `Actor` UUID。
2. 一个 Actor 同时最多一个有效控制玩家；授权只在当前服务器进程内有效；每次新授权分配
   单调递增 `generation`。`revoke` 删除当前授权并终止由该授权启动的在途 Move；重授权
   是新代次，旧 job/旧结果不得复活。玩家退出、Actor 不可用或服务器重启都不恢复授权。
3. **操作者 permission 与玩家控制授权是两条不同授权链**。新玩家路径不调用 `stopTasks`；
   它只在 Actor 当前没有其它 SkyLyn 控制/任务时启动。操作者 `/skylyn move`、`stop`
   保留现有入口、权限和语义；新增 grant/revoke 只放在既有 permission 2 根下。除显式
   `move_revoke` 外，操作者命令不撤销玩家授权。
4. 提交前检查当前 grant；在途每个 tick 在推进移动/判定到达前，再次核对 grant、玩家是否
   仍在线和 `generation`。失败以明确的 `AUTHORITY_REVOKED` 终止该 job，不生成 `ARRIVED`；
   已经发生的位移不回滚。撤权不等于原生取消或世界恢复。
5. 建议为**每个新命令来源的 Move 操作**复用 `CapabilityProcess` 已有 UUID 作为内存
   operation ID，并附来源、Actor、目标、授权代次、状态/原因。必要性是：没有它就无法把
   重授权前后的请求、旧终态和迟到结果分开，也无法提供只读结果查询。只保留有界内存记录，
   不写 NBT/世界/保存数据，不建跨重启账本。
6. `Applied` 仍为 **NOT_EXPOSED**。命令被接纳、内部 `ACTIVE/ARRIVED`、原版位置观测、
   AI 贡献和任务验收仍分开。本地“状态查询不到”是 `NOT_RETAINED`，不是可持久查询的
   UNKNOWN；不使用 `CapabilityProcess.State.UNCONFIRMED` 冒充。
7. 下一步需要的是**两个相互独立的真实 Minecraft 账户/真实客户端**验收，而不是 console
   或脚本 bot 代演玩家。本轮只给出方案和判据，不声称已运行。

## 1. 范围

### 1.1 本轮要回答的

- 现有 Minecraft 玩家身份、Actor 身份、已有“归属/赞助者”机制到底能证明什么、不能
  证明什么；
- 正式玩家 Move 授权的主体、建立、范围、撤销和代次；
- 复用 `MoveSession` 的最小准入/在途复检及回执；
- 最小 operation ID 和只读状态查询；断线、权限变化、Actor 丢失、跨维度、重启与未知结果；
- 实际双玩家/独立真实客户端验收矩阵，以及与 SKY-04-D 共同语义的对齐。

### 1.2 明确不做

不实现代码；不把 `/skylyn` 的所有管理命令开放给普通玩家；不新增持久 grant、重启恢复、
持久 UNKNOWN 账本或 dispatch ledger；不新增通用 HostProfile、CommandReceipt、跨域字段、
公共 schema 或 Runtime；不改变 `MoveControl`、寻路、威胁/范围规则；不新增 scheduler、
worker 或广播；不把 operator baseline 改名为 S0，不把 console 当真实玩家客户端。

## 2. 源码事实审查

### 2.1 Minecraft 玩家身份

- 在线模式登录使用 Mojang session 验证：`ServerLoginPacketListenerImpl` 在
  `hasJoinedServer(...)` 成功后取得 `GameProfile` 并以其 UUID 建立连接
  （本地 Minecraft 1.21.1 下载源码 `ServerLoginPacketListenerImpl.java:193-197`；
  随后 `ServerPlayer` 的构造与 `Player(Level, ..., GameProfile)` 使用该 profile）。
  `Player` 构造中执行 `setUUID(gameProfile.getId())`，并从保存数据恢复时再次以其
  `gameProfile.getId()` 设置 UUID（`Player.java:202-205,792-795`）。
- `MinecraftServer.usesAuthentication()` 直接返回 `onlineMode`
  （`MinecraftServer.java:1280-1283`）；正式 S0 的授权识别**只接受这个为 true 的服务器**。
  offline-mode / 离线 profile 的用户名与 UUID 可被冒名，不能当作真实玩家授权证据；本轮不
  设计离线 server 的降级授权。
- `PlayerList.getPlayer(UUID)` 是当前在线玩家的按 UUID 查询
  （`PlayerList.java:884-887`）；`ServerPlayer.getGameProfile()` 保留 GameProfile
  （`Player.java:1425-1426`）。设计只使用不可变的玩家 UUID，不使用名字、显示名、皮肤名
  或某个 `ServerPlayer` 对象身份。退出后重连的 `ServerPlayer` 是新登录实例，但 UUID 是
  同一账户；**授权和在线性必须显式重新建立，不因重连自动复活**。
- 现有 `/skylyn` 根字面量在注册时 `.requires(s -> s.hasPermission(2))`
  （[SkyLynMod.java:142](../../neoforge-1.21.1/src/main/java/skylyn/minecraft/host/SkyLynMod.java#L142-L142)）。
  所以普通玩家没有可到达的 SkyLyn move 入口；把根权限降到 0 会同时暴露管理面，不在
  本设计内。

### 2.2 Actor 的持久身份

- `SkyLynMod.Actor extends PathfinderMob`，没有单独的所有者 UUID 字段或可授予的控制权。
  它沿用原版实体的 UUID；原版 `Entity.saveAdditional` / `load` 保存和恢复 UUID
  （本地源码 `Entity.java:1678,1778`）。选择器、显示名和临时实体引用都不是稳定授权主体。
- Actor 的 NBT 有 `SkyLynAuto`、饥饿、库存、`SkyLynRecoveryIdentity` 等；读档明确把
  `autonomous=false`（[SkyLynMod.java:719-730](../../neoforge-1.21.1/src/main/java/skylyn/minecraft/host/SkyLynMod.java#L719-L730)）。
  所以现有持久实体记录既不恢复 Move job，也不恢复 autonomous 委托，更不构成玩家控制 grant。
- `MoveSession.live` 要求同活着的 Actor 对象仍由同一 `ServerLevel` 的 UUID 索引返回
  （[MoveSession.java:465](../../neoforge-1.21.1/src/main/java/skylyn/minecraft/host/MoveSession.java#L465-L465)）。
  卸载、替换、死亡、跨 level 迁移都可能使 job 非 ARRIVED 终止；没有“跟随实体重新绑定
  job”或“新实体继承旧授权”的当前行为。

### 2.3 已有归属/授权机制为什么不能直接当 grant

| 现有机制 | 源码事实 | 结论 |
|---|---|---|
| `SettlementSession.Group.sponsor` | 可选 UUID；由生成命令的 `ServerPlayer.getUUID()` 写入，console spawn/`auto_survival` 可为 null（[SkyLynMod.java:620](../../neoforge-1.21.1/src/main/java/skylyn/minecraft/host/SkyLynMod.java#L620-L632)、[SettlementSession.java:50](../../neoforge-1.21.1/src/main/java/skylyn/minecraft/host/SettlementSession.java#L50-L50)）。普通 settlement grant 不检查 sponsor 当前是否在线或拥有 permission（[SettlementSession.java:219-226](../../neoforge-1.21.1/src/main/java/skylyn/minecraft/host/SettlementSession.java#L219-L226)） | 是归属/档案/恢复查询用的历史 sponsor，不是每 tick 有效的玩家 Move 授权。范围是整个 settlement，不能缩成 Move grant |
| `RecoveryRecord.Identity` | 随 Actor NBT 保存 sponsor/group/维度/边界；`admits` 要当前 Actor、当前请求玩家 UUID、维度、范围、显式 gesture 等同时成立（`RecoveryRecord.java:3-14`）。`SkyLynMod.Actor.readAdditionalSaveData` 会恢复它（:728-730）；`SettlementSession.resume` 还检查在线、距离、视线、同维度、非旁观/创造等（:335-361） | 它最多是“显式重新授予新 lease 的候选身份”，**不是 live grant**；会跨重启保留，不能直接当 player move 授权，否则违反“不放宽持久授权/代次”目标 |
| `sharedAccess` / 箱子共享 | `sharedAccess` 只给当前 sponsor 的共享设施有限时窗（40 tick）的打开路径（[SettlementSession.java:4934-4940](../../neoforge-1.21.1/src/main/java/skylyn/minecraft/host/SettlementSession.java#L4934-L4940)） | 是自有设施的受限交互，不是控制 Actor 或 Move |
| `TeamSession` / `TeamLedger` | 成员按 Actor UUID，任务 id 为自己账本的 UUID；没有玩家 principal 或 grant（[TeamSession.java:13-17](../../neoforge-1.21.1/src/main/java/skylyn/minecraft/host/TeamSession.java#L13-L17)） | 可借鉴“任务/结果内存关联”，不能当玩家授权或公共 operation ID |
| `MiningAuthority` | `grants` 按 Actor UUID、空间范围和到期 tick；没有玩家来源/grant generation | 是 mining 范围许可，不是 Move 控制权；未授权玩家无法通过它取得 Move |

**结论：** 现有代码没有“玩家 → Actor 的当前 Move 授权”、没有玩家 grant generation、没有
每 tick 权限/在线复检。`sponsor`/恢复身份不能替代，也不应被新设计改写。
另外，`SettlementSession.Worker` 的 `interactionGeneration`/`interactionEpoch` 是
settlement 自身的交互/档案租约簿记（例如 `SettlementSession.java:758-759`），
`TeamLedger` 的 task id 也是 TeamSession 内部身份；两者都不是玩家来源或当前在线
控制权。新的 player Move generation 不复用这些内部值，也不把它们升级为跨会话授权。

### 2.4 当前 Move 控制路径

- `/skylyn move` 在 permission 2 根下；检查 Actor、同维度、已加载 target、`MoveSession.supported`
  后，先 `stopTasks(a)`，再 `session.assign(a,target)`，最后发送 `Move task assigned` 并
  return 1（[SkyLynMod.java:351-360](../../neoforge-1.21.1/src/main/java/skylyn/minecraft/host/SkyLynMod.java#L351-L360)）。
  `stopTasks` 会撤销 settlement/autonomous、maintenance、guard、team、combat 等多个会话
  （:134-140）。这是操作者接管，不是玩家 grant 的自然结果。
- `MoveSession.Job` 只有 Actor、level、target、威胁例外、deadline、memory、process 等
  （[MoveSession.java:34-45](../../neoforge-1.21.1/src/main/java/skylyn/minecraft/host/MoveSession.java#L34-L45)）；
  没有 source、玩家 UUID、grant/generation 或 operation ID 字段。
- `start` 私有、只检查边界和 `supported` 后把 job 放入 `jobs`（:284-292）；
  `assign` 返回 void，调用 `stop` 后调用 `start` 而不检查 boolean（:340-343）。
  `stop`/`finish` 当前只记录 Actor keyed 的 `statuses`，`finish` 才写 `SKYLYN_MOVE`
  （:455-464）；`close` 清空全部（:621）。
- `tick` 检查 `live`、deadline、边界、运动/路径/到达条件（:547-594），**没有**在每次
  drive 前检查操作者 permission、在线或 grant；`drive` 调用无返回值的原生
  `getMoveControl().setWantedPosition`（:427-447）。
- `CapabilityProcess` 为每个 job 生成随机 UUID 并保存小快照，但 MoveSession 只把
  `ARRIVED` 映射为 `OBSERVED`、其它 finish 映射为 `BLOCKED`，stop 为 `CANCELLED`；
  它不使用 `UNCONFIRMED`，也没有直接把快照暴露成命令或查询（`CapabilityProcess.java`）。
- 这些是 SKYM-03-D 已记录的 P-1a/P-1b/P-1c 缺口；本设计不把它们说成已解决。

## 3. 最小授权模型提案

以下字段、类名、命令名和结果词都是 **Minecraft 本地设计工作名**，不是冻结 schema、ABI
或公共枚举。实现可以改名词，但必须保持下面的可观察语义。

### 3.1 概念和主体

| 概念 | 最小内容 | 身份/生命周期 |
|---|---|---|
| player principal | `UUID player` | 经 Mojang profile/在线模式证明；作用域是当前服务器进程；名字/显示名不参与主体 |
| actor principal | `UUID actor` | vanilla 持久 Actor UUID；同一个 Actor 实体跨存档保持，不用名字、`Group.sponsor` 或 `RecoveryIdentity` 代替 |
| `PlayerMoveGrant` | `actor UUID`, `player UUID`, `long generation` | 仅在内存；一个 Actor 至多一个活动 grant；不写 entity NBT/保存数据 |
| 来源 `MoveSource` | `PLAYER_GRANT(player,generation)` 或 `OPERATOR`（可带发起操作者诊断 UUID/console 标记；不是权限） | 创建 job 时捕获；不是后续可变引用 |
| Move operation | 由 job 创建时捕获的 `operationId`、actor、target、请求来源/代次、状态、原因 | 仅内存；按有界历史保留；见 §6 |

**玩家控制授权**是 operator 显式授予的、允许 principal 对指定 Actor 请求普通 Move 的
当前资格。它不是 Minecraft 所有权、不是自己 spawn 的事实、不是 settlement sponsor、
不是 `autonomous`、不是 operator permission 2。

### 3.2 授权建立、撤销、代次

- **建立**只能由 permission 2 的 `/skylyn` 管理命令，针对当前在线 `ServerPlayer`（取
  `getUUID()`，不接受裸玩家名或离线名字）和当前存在/可解析的 Actor。服务器必须
  `usesAuthentication()==true`；不满足即拒绝 (fail closed)。
- 默认**一个 Actor 一个活动 controller**。同 `(player,actor)` 已有效时重复 grant 应
  幂等（同一个 generation，不重启代次）；若活动 controller 是别的玩家，必须先显式
  `move_revoke`，不能靠 grant 静默夺走。是否采用更宽松的“grant 自动替换”见待决项。
- 每次**新的** grant（含撤销后的重授）由服务器为该 Actor 分配一个不小于已见最大值+1
  的 `generation`；只有当前 `(player,generation)` 是有效 grant。服务器进程内不复用
  generation；重启后全部消失。
- **撤销**由 permission 2 的 `move_revoke` 执行：删除当前 grant，立刻把该 grant 的
  在途 Move 结束为 `AUTHORITY_REVOKED`，不等待下一次请求；不得触碰其它来源的 job。
- **玩家断开连接**：按该玩家 UUID 撤销其全部 grant，并终止由其 grant 创建的当前 Move。
  退出事件/在线查询任一提示玩家不在线，都不得继续驱动；见 §5。
- **重授权**是删除旧 grant 后的新 generation；旧 job/旧结果不能匹配新代次。旧操作
  记录若仍在内存则仍显示旧终态，绝不变成新的 `ARRIVED`。
- **操作者 permission 丢失**：grant 不绑定授予者的当前 permission；grantor 被 deop 或
  退出不会自动撤销已建立 grant，也不自动放过新的管理命令——管理命令在派发时按当前
  permission 2 拒绝。只有显式 `move_revoke`、玩家断线、Actor 不可用或服务器重启能使
  grant 无效；单次范围/维度前置失败只拒绝那次请求，不撤销 grant。若以后要记录
  grantor，只作诊断字段，不作有效期条件。

### 3.3 允许操作范围

玩家 grant **只**允许由该 player principal 在服务器线程提交：

1. 对该 Actor 的一次普通、固定目标、单 Actor、既有 `MoveSession` 移动；
2. 与现有 admission 相同的世界前置：调用者、Actor 与目标在同一 `ServerLevel`，目标已加载，
   且 `MoveSession.supported(actor.blockPosition(), target)` 成立；只使用既有的 32 格/
   垂直 8 格边界，不扩大寻路或权限；
3. 发起与查询自己的 operation 结果（查询不是动作授权）。

玩家 grant **不**允许：`/skylyn move` 这类 operator 接管、`stopTasks`、grant/revoke 管理命令、
操作其他 Actor、其他会话（mining、combat、settlement、team、guard、spawn 等）、改规则、
绕过原生许可、修改世界或读别的玩家 operation。`/skylyn stop` 是操作者停止，不是该玩家
grant 的撤销；grant 在 operator stop 之后仍有效（除非另有显式 revoke）。

**与已有归属的关系**：获得 grant 不自动把 settlement sponsor 改成玩家，不自动创建或
恢复 Settlement，不改变 `a.autonomous`，不把 RecoveryIdentity 当授权；反过来，既有
sponsor/恢复身份也不会自动产生 player Move grant。需要 move 就必须显式授予。

### 3.4 权限边界（两把不同的钥匙）

| 动作 | 需要 | 不充分 |
|---|---|---|
| console/op `/skylyn move`（现有） | 派发时 permission 2 | 只有 player grant、只有 sponsor |
| `/skylyn move_grant` / `move_revoke` | 派发时 permission 2 | 被授权玩家自己、普通聊天 |
| 玩家 `skylyn_player move …` | 当前 player UUID 的 active grant + 在线 + 范围/空闲；提交参数不改变 operator 权限 | 仅 permission 2、仅名字、仅 sponsor、过期 generation |
| 玩家查询自己的 op | operation 的 principal UUID 等于调用者（不要求当前 grant 仍存在，便于查看已撤销终态） | 别的玩家、随机猜 op ID |
| console/op 查询任意 op（如需） | permission 2 | 普通玩家 |

建议工作命令面（未冻结）：新的 permission-0、要求实际 `ServerPlayer` 的
**`/skylyn_player`** 根，只含 `move <actor> <target>` 与 `move_status <operation-id>`；
沿用 `/skylyn` permission 2 的执行 `move_grant <player> <actor>`、`move_revoke <actor>`、
`move_op <operation-id>`。绝不把现有 `/skylyn` 根降权、给每个子命令补门槛来“顺便开放”。
普通玩家尝试原 `/skylyn` 管理命令必须仍然是原版权限拒绝。

### 3.5 grant 的维度和在线语义

- grant 按 **Actor UUID** 生效，不按维度或距离分割；只有 player 与 Actor 同维度的提交
  才会被接纳。grant 在玩家换维度后不自动撤销；在当前 job 的固定 level 上，玩家去别的
  维度不使当前 job 失去资格（授权是身份授权，不是 proximity ACL）。
- Actor 被外部变更传送/换维度后，现有 `live` 与 job.level 绑定会使活动 job 非 ARRIVED
  终止；不会把 job 绑定到新 level。若同一持久 Actor 在另一维度重新加载，原 grant 仍
  只对同一 Actor UUID 有效；玩家必须到那个维度、通过同维度与范围前置后才能新请求。
- 这里不承诺跨维度寻路，也不允许“在另一维度对旧 level 的坐标提交”。若 lead 要更强
  的“玩家离开 Actor 维度即撤销”，那是单独的授权策略，见待决项 D2。

## 4. 提交前与在途授权复检

### 4.1 玩家提交顺序（不改变 operator 路径）

1. 新玩家入口解析实际 `ServerPlayer` 的 UUID（不能用名字），并在同一 server thread
   处理；先做基本 source/actor/target/维度/范围校验。任何失败直接拒绝，**不调用**
   `stopTasks`/`assign` 的破坏性步骤，不创建 job/operation。
2. 以 Actor UUID 查当前 grant：必须存在，`grant.player == caller UUID`，且当前
   generation 匹配。调用前不要求客户端提供一个代次；授权比较发生在服务器当前记录上。
   每次接受后记录捕获的 generation 到新 job。
3. 检查 Actor 当前**没有其它 SkyLyn 控制/任务**。不能只信 `busy()`：现有 `busy` 包含
   settlement/maintenance/legacy move/部分其它 session，但不包含所有 `guard`/`team`
   成员等；实现前要补一个只读、fail-closed 的“完全空闲”判据（活动 move、settlement/
   maintenance、autonomous、guard 启用、team 成员、其它 session busy 均拒绝）。
   活跃 job 也视为占用，**玩家不能用新请求替换它**。
4. 只在上述检查通过后，调用一个**无副作用先决条件的授权接纳方法**，构造
   `PLAYER_GRANT` source 和 generation，并取得实际接纳结果与 operation ID。
   若任何检查/start 失败，不返回“已分配”，也不留下新 ID。
5. 成功回执才返回 operation ID（不是 Applied）；失败返回 0/通用拒绝；query 另见 §6。

**关键**：玩家路径不得调用 `stopTasks(a)`。若调用，就能借“有 grant”取消 settlement/
team 等多任务，授权范围会被悄悄扩大到操作者接管权。这是本设计硬边界。
操作者原有 `/skylyn move` 路径仍可 `stopTasks`，保持原行为和 M1–M4 证据含义。

### 4.2 同请求、重复、重新授权

本 S0 的玩家路径在 Actor 仍有活动 job 时拒绝新的 `skylyn_player move`；这不是 M4 的
操作者“替换旧 job”语义，也不会覆盖另一个来源的 job。玩家若必须停止当前 job，可由
operator `/skylyn stop`（不撤 grant），或由 operator `move_revoke`（撤 grant）。两者
语义不同。此规则是“最小且不扩大玩家权限”的选择；若 lead 要允许同一玩家用同代次
自替换，必须另行定义旧 op 的 `REPLACED` 终态并重做验收。

### 4.3 在途逐 tick 复检与顺序

每个带 `PLAYER_GRANT` source 的 job 在 MoveSession 的 owner-thread tick 中按以下总序：

1. 如果 `live(j)` 失败（Actor 死亡/删除/对象不匹配/level 不再相同），按既有/新增的非
   ARRIVED 结果结束，并记录 Actor 不可用原因；不重新绑定另一个 Actor。
2. 在**任何 drive、路径继续或到达判定之前**，重新检查当前 grant：
   - actor 的当前 grant 存在且 `player UUID` 相同、`generation` 相等；
   - 该玩家仍由 `PlayerList.getPlayer(player UUID)` 解析为在线、同 UUID 的玩家；
   - `server.usesAuthentication()` 仍为 true；任何查找失败/异常按不授权。
   不满足则以 `AUTHORITY_REVOKED`（附 reason）结束该 job，立即停止本 session 的驱动，
   不再以旧 job 的运动目标调用 `setWantedPosition`，并且**不进入 `centered` 到达分支**。
   I2-R 澄清：Host 终止清理仍需取消 future/ticket、释放 reservation、停止导航和 sprint，
   并以 `setWantedPosition(currentX,currentY,currentZ,0)` 作零速安全停止。此调用不是旧
   Operation 的获权运动，不表示 Applied 或原生回滚；只能用于清理，绝不接收旧异步路径
   或重新发出旧目标。终态写入一次；清理前后旧 job 身份、授权代次均不得重新用于执行。
3. 只有授权仍有效，才继续现有 deadline、无进展、边界、路径搜索、step、arrival 判定。
   因此“该 tick 既撤权又满足目标条件”的线性化顺序是撤权优先，不记 ARRIVED。

revoke/断线事件在当前 server thread 立即失效并通知 MoveSession；即使通知迟到，下一
tick 的复检也会在驱动前停止 job。两边都遵循同一 grant/generation 判据，不能出现
“撤权后又驱动一步”的授权窗口。复检每 job 每 tick 只做恒定的内存查找，不需要新
worker/scheduler。

### 4.4 提交前撤销 / 线性化

Minecraft 没有 VERA 的独立 proposal/邮箱阶段，命令处理在 server thread 上相对 tick
串行。因此“提交前撤权”的可测含义是：grant 已撤销后再提交，命令看到无当前 grant 并
在创建 job 前拒绝；不存在把 old grant 的请求先缓存、稍后提交的队列。命令处理中再次
在构造接纳结果之前核对当前 grant，可排除理论上的命令内窗口；revoke 命令若先完成，
旧请求不可能被接纳；若 move 命令先完成，job 已存在，随后 revoke 走在途
`AUTHORITY_REVOKED`。验收要按服务器日志/tick 顺序记录这一线性化点，不伪造异步阶段。

### 4.5 接纳回执与 P-1a（未解决项继续登记）

- 当前 `MoveSession.assign` 是 void，`start` 的 boolean 未返回；所以现有 operator
  `/skylyn move` 的 return 1 不保证开始成功。**P-1a 继续是未解决风险，不因本设计而
  宣称关闭。**
- 任何新的玩家接纳路径必须使用能返回**实际接纳结果**的接口：没有成功创建 job 就没有
  成功回执、operation ID 或 `ACTIVE`。该接口可以在现有 `MoveSession` 上增加一个最小的
  “验证通过后返回 accepted(operationId)|refused” 方法，未接纳时不得先清空旧状态；
  具体签名和是否同时改旧 operator 调用是待批准实现项。
- 即使 return 1、打印 operation ID、operation 存在、`ACTIVE`，也都不是原生 Applied；
  `ARRIVED` 是本地路径判断；独立原版位置证据仍必需。

## 5. 生命周期和边界语义

| 事件 | grant 状态 | 在途 Player Move | operation/外部证据 |
|---|---|---|---|
| grant 建立 | 新 generation，actor→player 当前 grant | 不动既有非玩家/已运行控制，仅使未来玩家请求可能被接纳 | 记录 grant 建立；没有“作业已运行”的断言 |
| operator `/skylyn move` 或 `/skylyn stop` | **不自动撤销**；grant 仍有效 | 原操作者接管路径可 `stopTasks`/`session.stop`：job 非 ARRIVED 结束（STOPPED） | 旧玩家 op 记录终态 STOPPED；与 `AUTHORITY_REVOKED` 区分；原版位置不退回 |
| 显式 `move_revoke` | 删除当前 grant，保留 high-water generation | 该 grant 的所有在途 job 以 `AUTHORITY_REVOKED` 结束且不 ARRIVED | 旧 op 可查旧终态；已走位移保留；不发“原生取消”或回滚声明 |
| 玩家 logout/被踢 | 该 player UUID 的所有当前 grant 删除；重连不自动恢复 | 该 grant 的 job 以 `AUTHORITY_REVOKED`/原因 `DISCONNECTED` 结束 | 旧结果可留内存；重连同 UUID 身份仍须重新授权 |
| 玩家被 `/deop`（grantor 或者原 op） | 不因 permission 改变而自动撤销 grant | 已有玩家授权 job 不因 operator permission 改变而停 | 管理命令按新权限被拒绝；这是和 operator permission 分离的证据 |
| Actor 确认死亡/销毁（KILLED / DISCARDED；非取消的死亡） | 无论是否存在活动 job，当前实例绑定的 grant 立即失效；保留 high-water。原 UUID 再出现也必须显式获新 grant；旧实例或旧代次事件不得撤新版 | 既有 job 非 ARRIVED 结束（ACTOR_UNAVAILABLE），不重新绑定 | 无 ARRIVED 继承；同 UUID 的新实例也不恢复旧授权 |
| Actor 临时卸载（UNLOADED_TO_CHUNK / UNLOADED_WITH_PLAYER） | 不因临时离开撤销；仅释放实例绑定，真实重新加载的同 UUID Actor 恢复该代授权 | 旧 job 非 ARRIVED 结束，不续跑 | 重新加载后需显式新提交 |
| Actor 对象/level 失效而未确认销毁 | 不从一次 `live` 失败推断销毁；实例未合法转接时拒绝接纳 | 既有 job 非 ARRIVED 结束 | 不重新绑定旧 job，不凭对象失效制造死亡证据 |
| 玩家切换维度（principal 在另一维度） | 不自动撤销；仍是同 player/actor grant | 已启动、仍同 job level 的 job 不受影响（身份授权，不按距离）；不续新路径 | 新提交被同维度检查拒绝；回同维度可再用原 grant |
| Actor 被外部传送到另一维度 | grant 仍是同 Actor UUID；确认 CHANGED_DIMENSION 后可绑定该 Actor 的实际新 level 实例，旧对象事件不得影响其后继 | 现有 job.level 固定，`live` 失败，非 ARRIVED | 不跨维度续跑；在新 level 重新提交需 player 同维度和新 job |
| server restart | 所有 grant、generation、job、operation 记录均为空 | 不恢复、不重放；重连后不能自动 move | 旧 operation ID 查询 `NOT_RETAINED`；旧 `move_status` 默认 IDLE；中间位置可能留在世界但非本 session 成功/失败证据 |
| 查询失败/记录淘汰/退出 | 与 grant 无关 | 不产生或恢复权限 | `NOT_RETAINED` 仅表示内存查不到，**不是**未执行/失败/已完成 |

`ARRIVED` 的独立判据不变：内部分 `centered` / 目标 block+onGround 条件
（MoveSession.java:466,567），并须原版 `Pos/OnGround` 独立复核。若起点就在目标，零位移
也可以合法到达；本设计的正例仍选非零位移目标，不能用零位移证明移动能力。

## 6. operation ID 与内存状态查询

### 6.1 是否必要

**对正式玩家 S0 是必要的；对 M1 单次操作者闭环不是。** 当前 `move_status <actor>` 只有
actor keyed 的 recent string，不是 per-request 身份；旧 job 可被新 job 覆盖、stop/close
不写完成日志、同请求 M4 无 ID。没有 operation ID 就无法：

- 将“这次回执”与之后的状态/终态对应，或证明回执对应的是实际创建的 job（P-1a）；
- 把撤权前的旧终态与重授权后的新 job 分开，防止旧结果复活；
- 对“旧请求被 replace / 玩家断线 / 授权撤销 / 重启前的结果”给出可复核的查询边界；
- 支持只读状态查询而不混同同 Actor 的两次操作。

它**不是**幂等键/exactly-once 凭据/原生 Applied/任务完成凭证，也不能让旧结果取得新
授权。增加它只解决关联与可观察性，不引入通用 ledger，也不持久化。

### 6.2 最小操作记录

建议复用现有 `CapabilityProcess` 的随机 UUID 作为 `operationId`，避免另造 ID；新记录
只保存必要字段（名称非冻结）：

| 字段 | 说明 |
|---|---|
| `operationId UUID` | job 成功创建时才有；`CapabilityProcess` 已有 id（也可仅自己持有等价的 job UUID） |
| `actor UUID` | 当前持久 Actor 身份 |
| `target`/`dimension` | 固定目标与该 job 的 `ServerLevel`/dimension |
| `source` | `PLAYER_GRANT(player,generation)` 或 `OPERATOR`（可保留 console/op player 的诊断来源）；内部 session 发起的非命令 Move 不作为本 S0 的 public query 操作 |
| `acceptedTick`/`updatedTick` | 有界审计时间；不要求绝对 wall-clock |
| `status` | `ACTIVE`（等价于查询的 RUNNING）或最终 MoveSession 结果；新增 `AUTHORITY_REVOKED` |
| `cause` | 可选细分：`GRANT_REVOKED`、`PLAYER_DISCONNECTED`、`OPERATOR_STOP`、`OPERATOR_TAKEOVER`、`ACTOR_UNAVAILABLE` 或原 MoveSession 结果 |

不保存原始命令文本、凭据或任意玩家数据；不冻结 JSON/字段。operation record 不写 NBT、
SavedData、世界文件；ServerStopped 后随进程消失。

### 6.3 查询合同（工作提案）

新只读查询以 operation UUID 为键：

```
phase = RUNNING
      | ENDED(result=<terminal>, cause=<optional>)
      | NOT_RETAINED
```

- **RUNNING**：当前 `MoveSession.jobs` 中仍有该 operation，且对应 source 的授权在查询
  时仍有效；查询不驱动/不改变 job。
- **ENDED**：记录到实际终态。`result` 保留 MoveSession 的终态词（`ARRIVED`、`STOPPED`、
  现有失败码），再加新的 `AUTHORITY_REVOKED`；`cause` 只解释原因，不改写结果。比如玩家
  撤权、断线、操作者 stop 都是不同 cause，不能混为一个“取消”。
- **NOT_RETAINED**：无此内存记录；可能是从未存在、已淘汰或服务器已重启，不能推导出
  失败/成功/未执行。

查询权限：来源为 `PLAYER_GRANT` 的正常玩家只能按**当前 authenticated UUID == 该
operation source player UUID** 查询自己的记录（不要求 grant 当前仍有效）；普通玩家
不能看他人记录。permission 2 的管理查询可看任意保留中的记录（若实施该 admin 查询）。
非 principal / 非管理员不泄露状态；查询不得授予、延长或恢复 grant。

建议原 `move_status <actor>` 仍保留原输出/原语义作为 operator 兼容视图；不把它强行
改写成 operation 查询。新 query 不要合并进 VERA 或公共 CommandReceipt。

### 6.4 保留、淘汰和重启

- 每 Actor 只保留有界的最近若干**命令来源**操作记录（含活动 job；具体 N 在实现时
  固定并测试，建议不小于最近两个终态）并设置全局上限；不是无限账本。淘汰后查询
  `NOT_RETAINED`。I2-R 固定全局**硬上限 128**、每 Actor 8 条。新增前只淘汰最旧
  终态（先满足 Actor 上限，再满足全局上限）；不能淘汰 ACTIVE。若容量全为 ACTIVE，
  玩家 Move 在创建 job 前以 OPERATION_HISTORY_CAPACITY 拒绝，无 ID、无新 job、无
  状态覆盖；不影响旧 operator 路径。一个活动记录结束后可再次接纳。
- 活动 job 的记录必须存在；终态在淘汰前不可被后续 job 覆盖或改回 RUNNING。旧 op
  的终态不可因重授权变 ARRIVED。
- `close`/server stop 可以清空；重启后不存在旧查询结果。丢失记录不等于旧操作没发生。
- 若原本没有 operation ID（旧 operator 命令的历史完成日志），不要反推/补发 ID，也不
  声称它是正式操作身份。

### 6.5 建议的日志扩展（非冻结）

对新的命令来源 job，可在现有 `SKYLYN_MOVE ...` 末尾追加
`operation=<uuid> source=player generation=<n>`（operator 为 `source=operator`）以让
原始日志能与查询关联；原字段和旧内部 path 的日志含义不变。旧 operator 命令的接纳
错误（P-1a）仍未由此修复。是否追加日志属实现决策，不能把日志当作独立世界观察。

## 7. Unknown、Applied 与证据层次

| 层次 | 设计语义 |
|---|---|
| 提交前拒绝 | 命令 0/拒绝，无 job/无 operation；是同步否决，不是 `ARRIVED` |
| 已接纳 | `acceptAuthorized` 真正创建 job 后的 result + operation ID；只是 SkyLyn 接受 |
| 原生 Applied | **NOT_EXPOSED**。`setWantedPosition` void；无原生 receiver/回执，不改名、不伪造 |
| 执行/内部状态 | RUNNING / ARRIVED / STOPPED / AUTHORITY_REVOKED / 既有失败；是本地 session 语义 |
| 原版效果 | operator 独立读 `Pos/OnGround`；正例需目标成立且非零位移；内部 ARRIVED 不替代 |
| 任务验收/贡献 | 不在本 Move S0；`ARRIVED` 不等于 Task Completed 或 AI 功劳 |

**未知结果**：

- 在内存记录存在时，终态就是该 session 的已知本地结果；`AUTHORITY_REVOKED` 只表示不再
  授权驱动，**不证明**原生动量、残余移动或外部动作已经停止/没有效果。不能写成回滚或
  原生取消。
- 记录丢失/重启后 query 为 `NOT_RETAINED`，不是 UNKNOWN 已持久保存；对旧操作是否到达、
  是否发生不能从新 status 推出。报告用“历史未保留/结果未确认”文字，不填成功/失败。
- `CapabilityProcess.State.UNCONFIRMED` 仍未被 MoveSession 使用；本设计不启用它作为
  persistent UNKNOWN 台账。未来若有真实原生无回执/丢失证据，再单独决定是否需要。
- 超时、无进展、不可达的既有终态（如 `INVALID_OR_TIMEOUT`、`NO_PROGRESS`、
  `INSUFFICIENT_EVIDENCE`）不是 Applied 的否定，也不是原版效果不存在的证明；只用原版
  状态另行判断。actor 不可用与 timeout 的 cause 应尽力区分；无法区分就不假造。

## 8. 最小实现提案（未实施，待批准）

### 8.1 建议的改动面

1. **新增一个 server-scoped、纯内存的 `PlayerMoveAuthority`（工作名）**：保存
   actor→当前 `PlayerMoveGrant`、per-actor generation high-water、grant/revoke/logout/
   actor loss；提供 `currentFor(player,actor,generation)` 的只读判定、清理；不引用
   settlement 的 Group/sponsor，不写 NBT。
2. **SkyLynMod 注册**：保留 `/skylyn` 的 permission 2 根及全部旧子命令。新增一个只对
   实际 `ServerPlayer` 开放的新根（工作名 `/skylyn_player`），仅 move/own query；在
   `/skylyn` 下增加 grant/revoke 和可选 admin query。连接 `PlayerEvent.PlayerLoggedOutEvent`
   或等价 server 退出回调执行撤权/停 job；`started/stopping` 创建/释放内存对象。
3. **MoveSession 最小增量**：job 可带 `PLAYER_GRANT` source/generation；新增一个返回
   `accepted(operationId)|refused` 的授权接纳入口（不先清空其它控制）；把命令来源
   job 的 operation record 放进有界 map；tick 在推进/到达前做 grant 在线/代次复检；
   `stop/finish` 更新终态和 cause。继续复用 `CapabilityProcess` 的 id、现有
   `MoveControl`、现有 `supported`、deadline 和 CPU/worker 模型。
4. **不改**：`/skylyn` 原权限、原有 operator move handler 的 `stopTasks` 语义、
   `MoveControl`、路径/威胁算法、Actor NBT、settlement sponsor/RecoveryIdentity、
   既有 `move_status` 输出、测试 oracle。玩家路径不调用 `stopTasks`。
5. **实现前须补的只读冲突判据**：明确所有现有 session（包括 guard/team/autonomous）
   是否占用 Actor；不能用不完整 `busy` 误启动。若判断不了，拒绝玩家请求。

### 8.2 最小流程

```
player cmd:
 require ServerPlayer UUID
 validate actor/target/level/supported
 current grant? else refuse
 no conflicting SkyLyn control? else refuse (no stopTasks)
 session.acceptAuthorized(actor,target, PLAYER_GRANT(player,generation))
   -> accepted(operationId): reply ID; record ACTIVE
   -> refused: reply failure, no ID, no job
```

tick 对 player job：actor live -> 当前 grant 相同 player+generation 且在线 -> 才可
推进/判定；任何失效 -> `AUTHORITY_REVOKED` 并停。结果查询是只读。

### 8.3 实施时的测试边界（非本轮）

- 授权状态机单元测试：grant 幂等、异玩家冲突、撤销→重授权新 generation、旧代次失败、
  logout 全撤、高水位不复用、无持久化。
- MoveSession/准入单元或 test-only harness：未经授权不创建 job；grant 失效在 `drive`
  前终止且不 ARRIVED；已有非 Move 控制时不抢占；受权玩家不能借用 `stopTasks`；
  旧 op 终态不被新 job 改写；查询无副作用。
- 全量回归：SKYM-01/02/03 本来的测试与 SKYM-03-V 外部证据保留；不能修改 oracle 去
  掩盖差异。实现另获授权后才新增/运行代码测试，本轮没有新 C1/C2。

## 9. 真实双玩家/独立客户端验收方案（未运行）

### 9.1 环境与证据

- 从实施后的干净 commit 构建的同一 JAR；**online-mode=true**，server.properties 与
  whitelist/ops 明示，两个不同的真实 Microsoft 账户在独立客户端会话中登录（不同
  UUID；不得用 console、NPC、离线假玩家或同一账户两连接冒充“两玩家”）。
- 两个玩家默认 permission 0、非 op；operator console（或另设受信 op）只做环境准备、
  grant/revoke 和独立观测，不能代替玩家发 move 命令来宣称通过。
- 记录：登录 UUID 日志、server raw stdout、每条 player command 的客户端
  screenshot/录屏、operator console 的命令与 result/score、原版 `data get Pos/OnGround`
  /`execute if entity` 前后值、目标/世界 seed、JAR/commit hash。玩家输入证据来自真实
  客户端，客户端不可用的阶段如实 `BLOCKED_ENVIRONMENT`。
- 必须先在在线模式、两账户的真实会话；若环境只有一人/一个客户端，结果不能写成 C2。

### 9.2 场景矩阵（最低范围）

| 编号 | 真实玩家动作/operator 动作 | 通过必须看到的 |
|---|---|---|
| PC1 | P1/P2 在线，无 grant；P2 试 `skylyn_player move` | P2 被拒；Actor 位置不变、无 job/无 op record；P1 亦未凭空获权 |
| PC2 | operator `move_grant P1 actor`；P1 发合法新 Move | P1 收到实际 operation ID；内部 ACTIVE；原版位置真有位移；终态 `ARRIVED` 且独立位置满足目标、OnGround、非零位移；grant generation 一致 |
| PC3 | 保持 P1 grant；P2 再试 move、试 `/skylyn move`/管理命令 | P2 被拒且无 job、Actor 不动；P1 grant/其已结束终态不受影响；P2 不能读 P1 的 op |
| PC4 | P1 发起合法 Move；operator 在 ACTIVE+真实位移、未到达时 `move_revoke actor` | 该 op 结束为 `AUTHORITY_REVOKED`，之后无 ARRIVED；位置未回滚、未到目标；P1 再 move 被拒 |
| PC5 | operator 再 grant P1（新 generation）；P1 发新 Move；查询旧 ID | 旧 ID 仍是旧 revoked 终态、不复活；新 ID/新 job 才可 ARRIVED；两代次可区分 |
| PC6 | P1 有 grant、Move 在途时关闭真实客户端；等 server 发现断线后重连 | 在途 job 以 AUTHORITY_REVOKED（原因 disconnect）结束、无 ARRIVED；重连后无旧 grant、新 move 被拒；重新 grant 后才可用 |
| PC7 | P1 有 grant、Move 在途时正常停服并**同世界**重启；P1 重连 | grant/job 不恢复；`move_status=IDLE`；旧 op `NOT_RETAINED`；重连无自动授权；operator 新 grant 才可再次 move |
| PC8 | P1 在 overworld 有 grant，去 nether 试旧 actor 坐标；回同维度再试；operator 另行把 Actor 传送跨维度 | 跨维度提交在创建 job 前被拒、Actor 不动；回同维度原 grant 可用；Actor 跨维度使既有 job 非 ARRIVED 截止、不续到新 level |
| PC9 | P1 有 grant、Move 在途时 operator 销毁/杀死 Actor | 既有 job 非 ARRIVED 结束；旧 grant 不转移到新 Actor；新 Actor/UUID 需要另行授权 |
| PC10 | 可选扩展：op 玩家 grant P1 后被 `/deop`；或 operator `/skylyn stop` P1 的 in-flight job | 前者 P1 当前 grant 不自动撤销但 deop 玩家不能管理；后者终态 STOPPED、grant 仍在（operator stop 不等同 revoke）；P1 可在空闲后重新请求 |
| PC11 | P1 在已有活动 Player Move 时再发同请求 | 当前设计拒绝第二次、旧 op 保持 RUNNING，不新建 job；operator 的 M4 替换语义另案保持，不混为一条合同 |

最低门槛至少覆盖 PC1–PC6、PC7（重启无恢复）；PC8/9/10/11 用于边界与
权限分离，也建议在同一轮真实客户端中完成。未完成的关键项状态为 UNTESTED/
BLOCKED_ENVIRONMENT，不用 console 结果替代。

### 9.3 通过判据

- PC2 这类正向：**command acceptance（有 operation ID）≠ Applied ≠ ARRIVED ≠ 独立目标**；
  必须同时具备客户端可见回执、内部终态和独立原版位置，且非零位移。
- PC4/6/7：没有 `ARRIVED`，不自动消失成成功；已发生位移保留，不能要求游戏状态回滚。
- 所有负例：Actor 无实际移动、无新 job、无成功回执；拒绝后系统仍可正常服务。
- 真实世界用隔离专用世界和正常存档；保留录屏、stdout、commands/operator transcript、
  原版数据读数、前后状态和 versions/hash。不得用强制 fixture 假装普通玩家权限。

## 10. 与 SKY-04-D 双领域合同的同步

1. **共同的是语义审查，不是实现**：本设计逐条遵守四线分离（提交/内部状态/独立效果/
   任务）、当前授权复核、旧代次不复活、未知不伪造、拒绝/不支持显式。不引入共同
   `CommandReceipt`、`HostProfile`、`EffectObservation`、`Task`、Host ABI 或 Runtime。
2. **Applied 硬差异保持**：Minecraft 继续 `Applied=NOT_EXPOSED`；VERA 的 receiver
   回执不能移植/命名覆盖到 MoveControl。不存在“因为双领域比较同步就补一个字段”。
3. **没有共享 ledger**：本设计的 grant/operation/query 只是 Minecraft server-process
   内存内的局部对象；不建跨域公共 ledger，不建跨重启 dispatch 账本；不能替代
   VERA 的邮箱/回执或 SKY-02-D 的持久账本要求。
4. **没有公共 schema**：generation、operation ID、query 状态、cause 只作为本域实现
   词；字段/枚举不冻结、不进主仓规范。未来若两域都有可比较真实 C2，再按 SKY-04-D
   的阈值评估是否抽象。
5. **状态同步**：SKY-04-D 从原稿 `a6a6aae` 到当前增量 `0c4ffb94` 已纳入 6.2 的
   SKYM-03-V 正式验收（`fb49ae3`）：六场景把 operator baseline 的 M1–M4/E1/E2 从
   设计推进到受限实测，但仍不是正式玩家授权 S0、S0-T10 C2、持久恢复或跨域 C2。
   当前比较仍明确 `Applied=NOT_EXPOSED`、accepted baseline 的 operation ID 为
   `ABSENT`、玩家 auth 仍 OPEN，且不冻结公共 schema/Runtime/ledger。本设计只是
   对“玩家授权下一步”的 Minecraft 本域最小提案，不修改该比较的结论；其原稿正文
   历史与增量状态均保持。

## 11. 待批准决策

以下均为 DESIGN_ONLY；请 lead 批准/修改，不直接进入实现。

| ID | 决定 | 推荐 | 若不批准/影响 |
|---|---|---|---|
| D1 | 玩家入口采用独立新根，保留 `/skylyn` permission 2 完全不变 | 是；新根只含 move 和自己的 op query | 若降低旧根权限，会暴露广泛管理面，需要重新做权限审计，不是最小实现 |
| D2 | grant 以 `(actor UUID, player UUID, generation)` 表示；一 Actor 一 controller；不按维度/距离绑定；在线模式和登录 UUID 才可 grant；logout/restart 清空 | 采用，且 grant 只由 permission 2 管理；同玩家重 grant 幂等，异玩家需先 revoke | 若 grant 持久跨重启或按维度，是不同产品/安全合同，需扩大设计与验收 |
| D3 | 玩家路径不调用 `stopTasks`，只在完全空闲时接纳；活动 Player Move 不替换 | 是；operator 原 M4 保持自己的现状，不改写为玩家语义 | 若允许玩家抢占 settlement/team，或同玩家替换，授权范围/终态需另定 |
| D4 | 新玩家回执必须由实际 `acceptAuthorized` 的成功返回；新路径不使用 void assign，失败不报成功 | 是（最小实现的前提）；旧 operator 的 P-1a 仍单列未解决，不借此宣称已修 | 若不批准，新玩家路径无法保证“有 ID 必有 job”，只能保持设计/不实现正式 S0 |
| D5 | 为命令来源 Move 引入内存 operation ID（复用 CapabilityProcess id）和只读 query；有界保留，不持久 | 是；能给实际回执/旧结果查询 | 若不需要，只能保留 operator baseline 或退回到无法区分同 Actor 多次请求的弱验证，S0-T05 不成立 |
| D6 | 明确撤权/断线/actor lost 的终态：`AUTHORITY_REVOKED` 等非 ARRIVED；撤权不声称回滚/原生取消；重启 `NOT_RETAINED` | 是；验收看到实际结果 | 如果用 `STOPPED`/`BLOCKED` 混掉原因，无法区分 operator stop、grant revoke、断线 |
| D7 | 正式验收门槛：至少两个不同真实账户的真实客户端 PC1–PC7（建议补 PC8–11）；console/bot 不替代；Applied 永不冒充 | 是 | 若环境不满足，保持 UNTESTED/BLOCKED_ENVIRONMENT，不能报玩家 S0 C2 |

## 12. 6.2 已有外部证据的保留（不纳入本 commit，不修改）

以下为 6.2 已接受的 SKYM-03-V 外部证据；它们目前不在 Git，但必须继续冻结保存，仓库里的
oracle 不能单独复现六场景：

- 根：`E:\Projects\skylyn-minecraft-skym03-v-verification`
- `run_operator_move.py` SHA-256
  `9f076faed7670d6294144b3d937092fb9e5f4173f5215e9d865f2a3529650a05`
- `audit_authoritative_01.py` SHA-256
  `c8a6e3f45fbffd6eb3c2da106d9bd5f5c6ea9c2138b4234a67a14c2885e030ed`
- `evidence\authoritative-01\run-manifest.json` SHA-256
  `15367ba86aff48d17d70ae2ada529f0b83077449fc52c6ffb4bf98997eb8b4be`
- `evidence\authoritative-01\overall-result.json` SHA-256
  `8655d6d36d134782eea160c492fb4c811b7b179b34936b29860643a6c2a91062`
- `authoritative-01-audit.json` SHA-256
  `42c3d08e04bc5d783acbe3a7734febeb2719aa7040521fa979a9495eeebeb2b4`
- `SKYM-03-V-SUMMARY.md` SHA-256
  `63ae91708eb7826aa2c8da5090b8c5d9219ad74136782657e6a624fb841702aa`
- `SKYM-03-V.diff` SHA-256
  `e4f8e91e0ad6c90495f59b9ca2aa47d9e93c2c23c1a674b5921ee610d20d1f32`

证据入口：[SKYM-03-V-SUMMARY.md](../../../skylyn-minecraft-skym03-v-verification/SKYM-03-V-SUMMARY.md)、
[authoritative-01 总体结果](../../../skylyn-minecraft-skym03-v-verification/evidence/authoritative-01/overall-result.json)、
[独立审计](../../../skylyn-minecraft-skym03-v-verification/authoritative-01-audit.json)。
本设计不移动/覆盖它们，也不把外部文件放入 Git。

## 13. 限制

- 本文未实现授权、未运行真实玩家客户端、未改任何 Java/测试/服务器证据；不把设计中的
  M4 操作者验收、E1/E2 或 SKYM-03-V 的六场景移用为真实玩家 S0 通过。
- 未提供完整 HostProfile、原生取消、任务验收、跨重启恢复或公共 Runtime。
- `P-1a` 仍是既有 operator path 未解决风险；`P-1b` 的 operation/source 和 P-1c 的玩家
  授权仅在此设计；没有 production 代码、没有新 C1/C2。
- 所有正式 S0 玩家结论仍 `UNTESTED`（需实现+真实客户端）或 `BLOCKED_ENVIRONMENT`
  （缺客户端/环境）。
