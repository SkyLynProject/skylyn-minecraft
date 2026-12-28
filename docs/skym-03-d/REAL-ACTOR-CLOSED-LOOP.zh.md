# SKYM-03-D：真实 Actor 行为闭环设计审查

状态：**DESIGN_ONLY**。本文件只做源码审查、合同映射和最小纵向验证设计，不修改生产
代码、不新增命令/执行接口、不建调度器、不扩大 Actor 权限，也不改变 SKY-02-V。

- Minecraft 工作树基线：`86a54675d10d3c64e07e598628c5ea6b6c92f194`，
  分支 `agent/skym-03-d-design`。
- 语义依据：`../skylyn-sky02-v/docs/proposals/SKY-02-D-PRODUCTION-HOST-BOUNDARY.zh.md`
  与 `../skylyn-sky02-v/docs/proposals/SKY-02-V-R26-HF1-CONFORMANCE.zh.md`
  的提交 `f5e2f4b2a35d8a02c89cbeab6f8c2800e052f06c`。后者是 VERA20K 的映射/证据，
  本文件只借用其状态区分、检查项和证据边界，不把 VERA20K 的 PASS 移用到 Minecraft。
- 本轮没有构建或启动 Minecraft 服务器；真实服务器可运行性、最小验证的命令和判定见 §6。

## 0. 结论

1. 选择**已有的 `/skylyn move` + `MoveSession` + 原生 `MoveControl`**，不新增观察或执行
   命令。它是单 Actor、固定目标、真实世界移动，形状最接近 SKY-02-D §5.2 的 S0；
   已有 S01-L 的原始移动记录可证明这不是纸面路径，但该历史记录不是本轮的 C2。
2. 当前代码可以直接观察到：命令是否返回 1、`ACTIVE/ARRIVED/STOPPED/...` 的内部状态、
   日志 `SKYLYN_MOVE`、以及通过原版命令读取的真实 `Pos/OnGround`。**没有独立的
   “原生已应用（Applied）”回执**：`MoveControl.setWantedPosition` 是无返回值的原生调用。
   不能把命令返回 1、`drive()` 调用或 `ACTIVE` 写成 Applied。
3. `return 1` 是操作者命令在预检查后的接纳返回，不是移动发生；`move_status=ARRIVED`
   是 MoveSession 的本地位置条件，可能由“一开始就在目标”得到。最终目标完成必须是
   **独立原版观察**与内部终态同时成立；正常闭环还要求相对起点发生了真实移动。
4. `/skylyn move` 是**操作者权限（等级 2）下的 legacy 会话命令**，不读取玩家的持久
   授权/代次，也不检查 `a.autonomous`；成功路径反而调用 `stopTasks` 清掉 autonomous
   和已有 settlement 控制。它不能冒充“当前玩家授权范围覆盖的 S0”。
5. 因此下一步最有价值的动作是：先用现有 `/skylyn move` 做**单 Actor、孤立世界、
   操作者控制台**的纵向证据；所有玩家授权、权限撤回、真实客户端相关项保持
   `BLOCKED_ENVIRONMENT` 或 `UNTESTED`。若要把结果升级成正式 S0，再单独决策
   §8 的最小生产接口提案，本轮不实施。

## 1. 范围、保留项与非目标

### 1.1 本轮覆盖

- 核对 `/skylyn move` 从命令入口、接纳/副作用、服务器 tick、原生驱动、内部完成
  判定到外部状态观察的整条路径。
- 对照 SKY-02-D §3/§5 的合同组、§7 失败语义与 SKY-02-V §3 的状态区分、§5 的
  `S0-T01..T10` 给出 Minecraft 当前映射。
- 设计可在全新隔离 Minecraft 专用服务器上执行的最小纵向测试，不启动它。
- 记录重复请求、提前拒绝、权限撤回、未知/丢失的可由现有代码证实的语义。

### 1.2 明确不做

- 不改生产代码，不加 `move` 命令、新命令分支、任务/操作 ID 接口、持久账本、调度器、
  取消接口或观测 HTTP/ABI；不新增跨领域 runtime 依赖。
- 不修改 `observe_block` 的 SKYM-01/02 回执语义、根命令权限或 `ObservationExecution`。
- 不把单 Actor 短场景写成 Minecraft 固定 16 Actor/24000 tick 综合实机验收，也不把
  控制台当玩家客户端。完整标准验收与真实客户端环境仍是独立事项。

## 2. 已存在行为的选择

| 候选 | 现成入口/路径 | 可取之处 | 本轮不选的原因 |
|---|---|---|---|
| **A. 操作者单 Actor 移动** | `SkyLynMod.java:351-360` → `MoveSession` | 单 Actor、固定坐标、原生移动、真实状态改变；与原 S0 的“普通移动”最接近；已有日志解析器 | 授权只有命令源 permission 2，无持久 grant；无原生 Applied/operation id（这些如实列为缺口） |
| B. settlement 自动移动 | `SkyLynMod.java:211-213` → `SettlementSession` → `MoveSession` | 有 sponsor、`autonomous`、lease、generation/epoch 和移动边界（`SettlementSession.java:249,618,750-760`） | 入口是自治计划/多阶段调度；没有“指定单目标的一次移动”现有命令。硬拿它做单步会测到规划器，且 `auto_survival` 会用无 sponsor 的 Group 重新 grant |
| C. team 移动 | `SkyLynMod.java:334-338` → `TeamSession.submit` | 有 `TeamLedger` 任务与 `ARRIVAL_OBSERVED` 包装 | 按队伍成员分配、可多 Actor，需要队伍前置；还受成员 busy 等条件影响，不是单 Actor 的最小切片 |

选 A。方案 B/C 不是错误实现，只是会把本轮证据重点从“一条已有真实动作的闭环语义”
移到一个更大的调度/协作系统；本轮不改变它们。对 A 的缺口不靠新增权限或新命令补。

## 3. 现有 `/skylyn move` 路径核查

### 3.1 命令入口与提前拒绝

`SkyLynMod.java:142` 整个 `/skylyn` 根节点 `.requires(s->s.hasPermission(2))`；本命令
没有更高或更低的额外要求，本轮也不改变它。

`SkyLynMod.java:351-360`：

1. 解析 actor 和 `BlockPosArgument.getLoadedBlockPos(c,"target")`。**已加载目标**由原版
   `getLoadedBlockPos` 在进入 execute 回调前检查；未加载/越界的参数解析失败不算本
   命令处理器的内部拒绝，不能拿来证明 §3.1 的返回 0 语义。
2. `session==null`、非 `SkyLynMod.Actor`、actor 不在命令源维度、或
   `MoveSession.supported(actor.blockPosition(), target)` 为假时，调用
   `sendFailure(Component.literal("Expected a SkyLyn actor and a loaded target within 32 blocks and 8 vertical blocks"))`
   并 `return 0`。其中 `supported` 是 `MoveSession.java:68` 的
   `distSqr<=1024 && |dy|<=8`。
3. 上述守卫位于 `stopTasks(a)` 和 `session.assign(a,target)` **之前**；提前拒绝不会
   撤掉 actor 正在进行的任务。非 Actor/跨维度/超范围的详细程度被合并成一条通用文本，
   不暴露额外实体或维度数据。
4. 守卫通过后，先 `stopTasks(a)`，再 `session.assign(a,target)`，最后无条件
   `sendSuccess("Move task assigned")` 并 `return 1`。

`MoveSession.assign` 是 `void`（`:340-343`）：先 `stop(actor)`，再对 server level 调用
`start`；`start` 返回 `boolean`（`:284-292`），可能因 `admitted` 边界或
`supported` 失败而写入 `OUTSIDE_SCOPE`/`UNSUPPORTED_RANGE`。**命令没有检查这个
返回值**。在无并发、非空 session、已加载目标和无残留边界的常规直接路径上，前面的
范围检查与 `stopTasks` 通常会使其成功；但“命令返回 1 ⇔ job 已创建”不是由代码显式
保证的。这是待验证/待决的接纳语义缺口，不是本轮要改的缺陷。

### 3.2 成功接纳的真实副作用

`SkyLynMod.java:134-140` 的 `stopTasks(a)` 会先 `settlement.revoke(a)`（有 settlement
worker 时会取消/归档该 worker 并清移动边界，`SettlementSession.java:750-770`），然后
设置 `a.autonomous=false`，并停止 maintenance、guard、team、combat、toolGoal、gather、
smelt、production、mining、pickup、move 等会话。故一次“成功分配移动”不是纯提交通知，
而是操作者对 actor 的接管：它撤销其它控制，再创建一个独立内存 job。

`MoveSession.start` 的 job 字段只有 actor、level、target、威胁例外、deadline 等
（`MoveSession.java:34-45`），没有命令源、玩家 UUID、授权引用、代次或操作 ID。
命令执行结束后，这个 job 继续由服务器 tick 驱动；它不会重新核对操作者是否仍有
permission 2、是否已退出或是否仍是同一个授权主体。

### 3.3 服务器执行与原生移动

- `SkyLynMod.started` 创建唯一的 `MoveSession`（`SkyLynMod.java:103`）。
- 每个 `ServerTickEvent.Post` 在实体 tick 后调用 `session.tick(server)`，然后其它
  session（`SkyLynMod.java:106-113`）；这是 owner-thread 路径。
- `MoveSession.tick`（`:547-594`）递增 session tick，检查 actor 仍为同一 live 实例
  （`:465`、`:551`）、边界、`deadline`（start tick + 2400）、最近运动、路径当前 step
  和完成条件；正常情况下按路由推进。
- `drive`（`:427-447`）设置 sprint、`setShiftKeyDown(false)`，然后调用
  `actor.getMoveControl().setWantedPosition(v.x,v.y,v.z,speed)`。这是原版
  `MoveControl` 移动请求，**不是传送**；`MoveSession` 自身不在此调用中写方块。
  `setWantedPosition` 返回 void，所以没有可当作“原生 Applied”的返回回执。
  A 方案不走 vanilla goals；`Actor.registerGoals()` 保持为空（`SkyLynMod.java:751`）。
- 命令处理与服务器 tick 都在 server thread；Path 搜索可用既有 `cognition` 线程池，
  tick 不等待推理；这里没有新 worker。

### 3.4 完成判定、回执与观察

- `MoveSession.status`（`:73`）只返回：若当前有 job 则 `ACTIVE`，否则取
  `statuses` 里的最近值，默认 `IDLE`。`move_status` 命令（`:361-364`）总是对合法
  Actor 返回 1 并打印该字符串；它不验证当前位置，也不是对某个操作 ID 的查询。
- `finish(j,s)`（`:458-464`）把 `ARRIVED` 映射为 `CapabilityProcess.State.OBSERVED`，
  **其它所有非 ARRIVED 都映射为 `BLOCKED`**，然后打一条 `SKYLYN_MOVE` 日志并调用
  `stop`。`MoveSession` 没有使用 `CapabilityProcess.State.UNCONFIRMED`。
- `centered`（`:466`）要求 `onGround`、blockPosition 等于目标，且水平坐标距目标块中心
  小于 0.3；`tick` 的提前完成分支（`:567`）还接受 `step==null && onGround &&
  blockPosition.equals(target)`。**若 actor 一开始就在目标，也会直接 `ARRIVED`**。
  所以 `ARRIVED` 本身不能证明发生过实际移动；正常闭环测试必须另记起点/终点和
  非零位移。现有 `tools/movement_evidence.py:13-14,21-26` 也把零位移到达单列并将其
  排除在等待比之外。
- `finish` 的日志是 `actor/target/result/continuous/retries/.../distance/...`
  （`:461-462`），没有 `operation_id`，也没有绝对 tick/来源。它就是现有证据入口；
  但它是 MoveSession 的内部完成报告，不是第二个独立观察，且 `stop`（`:455-457`）与
  `close`（`:621`）不发这条日志。
- 外部证据可直接使用原版 `/data get entity ... Pos`、`OnGround`（必要时 `Motion`），
  通过操作者控制台读取；无需新增观察命令，也不增加任何玩家可见广播。对 `ARRIVED`
  的独立 oracle 必须按上面的同一位置条件检查实际 `Pos` 和 `OnGround`，不能只读
  字符串“ARRIVED”。

### 3.5 失败、重复、撤权与未知

| 情形 | 当前源码语义 | 对正式合同的意义 |
|---|---|---|
| 提交前非法 | 非 Actor/跨维度/超范围 → 通用 `sendFailure` + 0，且不 `stopTasks` | 已有同步拒绝，但原因合并；未加载目标由原版参数阶段拦截，不算内部拒绝 |
| 提交前无玩家授权 | `/skylyn move` 没有持久 grant/generation 字段；只要求命令源 permission 2 | **S0-T03 不能在当前入口上测试**；当前根本无法表达“提案已读、提交前被撤权” |
| 准入后撤权/接管 | 显式 `/skylyn stop`、`auto_revoke` 经 `stopTasks` → `session.stop`；`halt` 把 move control 目标设为自身，状态 `STOPPED`，已有位移不回滚 | 有操作者接管/停止语义；没有与某个玩家 grant 绑定的续行核对，不能写成 AUTH 完成 |
| 只改操作者权限/玩家下线 | job 没有 source，`tick` 不检查权限；操作者失去权限或离开不会停 job | **当前行为**；如要完整 S0，这是权限撤销缺口 |
| 同目标重复 / 重复投递 | 每次 `/skylyn move` 都先 `stopTasks`，`assign` 又 `stop` 旧 job；前一个 job 消失，新 job 从当前真实位置开始。无去重、无 exactly-once、无操作 ID | 同内容不幂等；旧 job 可没有 `SKYLYN_MOVE` 日志。不能用它通过 S0-T08 的去重/迟到合同，只能记录既有语义 |
| 已到达后再次请求 | 仍返回 1 并新建 job；若还在目标，下个 tick 可能直接 `ARRIVED`（零位移） | 重复请求会产生新的完成记录，不能把日志条数当独立效果数 |
| 无移动/阻塞/超时 | `NO_PROGRESS`、`INVALID_OR_TIMEOUT`、`INSUFFICIENT_EVIDENCE`、`BLOCKED_RETRY_LIMIT`、`MOVEMENT_ERROR` 等非 ARRIVED 结果；不会自动重发整个 move 请求 | 有界失败路径存在；但 `INVALID_OR_TIMEOUT` 等并入内部 `BLOCKED`，没有 `UNCONFIRMED` |
| 结果丢失/服务器关闭 | ServerStopping 调用 `session.close`，逐个 `stop` 并清空 `statuses`；`stop` 不写 `SKYLYN_MOVE`。重启后 `sessions`/`statuses` 都是新建空状态，默认 `IDLE`，不恢复 job | 重启后无法从游戏内状态得知旧操作结果；中间位移可能留在已保存世界。**不是 UNKNOWN 枚举，而是历史丢失/默认 IDLE**；没有自动重放，也没有可归因的持久记录 |

补充：`/skylyn stop` 的 handler 返回 1，`auto_revoke` 也返回 1；二者是现有命令的
控制操作，不新增权限。`Actor.readAdditionalSaveData` 将 `autonomous=false`
（`SkyLynMod.java:727`），也不从 NBT 恢复任务。任何“重启后继续/证明完成”的说法
都没有当前实现依据。

## 4. 与 SKY-02-D / SKY-02-V 状态语义对齐

| SKY-02-V §3 的状态类别 | Minecraft A 方案中的当前对应 | 本轮判断 |
|---|---|---|
| 输入/提案、排队 | 无独立队列/提案对象；命令在服务器线程直接处理 | 不映射为完整 CommandProposal；`return 1` 前只有同步预检查 |
| Queued/Sealed（worker 接收） | 无此层；MoveSession 是内存 job | 不适用；不能把 `ACTIVE` 当作 worker 邮件状态 |
| Accepted/Admitted | 命令结果 1 + 文本 `Move task assigned`；`start` 是否成功未被返回绑定 | 可作为**操作者请求接纳的可观察返回**；存在 §3.1 的保证缺口，不是正式 host `CommandReceipt` |
| Applied（原生回执） | `MoveControl.setWantedPosition` 无返回值；无原生应用事件 | **NOT_EXPOSED**；不得用 `drive` 调用、`ACTIVE` 或结果 1 充当 |
| Goal reached | `centered` → `ARRIVED`；`move_status` 与日志同源。原版 `Pos/OnGround` 是独立观察 | 可做**内部终态 + 独立原版观察**的二元证据；零位移 ARRIVED 不能算移动成功 |
| Refused | 同步提前返回 0 和通用文本；路由失败在内部终态/日志 | 有拒绝路径，原因合并；与原版的参数解析错误分开报告 |
| Cancelled（未执行队列） | 无队列撤销；`stopTasks`/`stop` 结束活动 job；不撤回已发生移动 | 不能称原生取消或回滚；当前仅操作者接管/停止 |
| Unknown / Indeterminate | 有超时/失去 live 的终态；没有 `UNCONFIRMED`；重启后 IDLE | **对齐不足**；需明确区分“已知未到达”与“结果不可知”；当前不承诺后者 |

因此这份设计只声称“现有 operator command loop 的源码映射与测试方案”，不声称
Minecraft 已有完整 `HostProfile`、正式 `CommandReceipt`、`EffectObservation`、
operation/grant 身份或 C2 通过。

## 5. SKY-02-D §8 / SKY-02-V §5 的逐项映射

这里的 `UNTESTED` 表示本轮设计不改代码、未运行；`GAP` 表示当前 Minecraft 入口
没有对应可观察语义，不能靠测试标签补出来。

| 检查 | Minecraft 当前映射与本轮状态 | 后续证据/说明 |
|---|---|---|
| S0-T01 能力真实 | **GAP/UNTESTED**。没有 Minecraft `HostProfile`，也不存在取消支持声明；命令存在不等于正式 profile | 未来若需要，只做只读声明并明确 unsupported，不在本轮加接口 |
| S0-T02 正常闭环 | **可测，UNTESTED**。`/skylyn move` 接受 → `ACTIVE` → 真实位移 → 原版位置与内部 `ARRIVED` | §6 M1；必须写清 `Applied=NOT_EXPOSED`，实际到达另证 |
| S0-T02b Applied 但未到达 | **GAP（Applied 不存在）**。可另测“已接纳且未到达” | §6 M1 的中间采样只证明接纳≠到达；§6 E1 可补充阻塞/未到达；都不能标成 T02b 全过 |
| S0-T03 提交前撤权 | **GAP（无 grant/epoch/提案阶段）**。不能把操作者命令当成已授权提案 | 真实玩家提交前撤销 `UNTESTED`；当前入口无法表达 |
| S0-T04 已接纳后在途撤权 | **部分可测**：M3 的 `/skylyn stop` 是现有**操作者停止**，不是玩家 grant 撤销；已走位置保留 | §6 M3；玩家权限变化/断线 `BLOCKED_ENVIRONMENT` |
| S0-T05 重新授权/旧结果迟到 | **GAP（无 grant 代次/操作 ID）**。`stop` 后重新 move 是全新 job；旧日志没有 ID 可核对 | 不以新的成功覆盖旧“未知必达/已撤”结论 |
| S0-T06 原生拒绝与不可用 | **部分可测**：M2 验证非 Actor、错维度、超范围；内部路由失败可读代码 | 原因不细分不是通过；规则禁止/机制不支持/条件暂不可用无法分别断言 |
| S0-T07 已接纳但无效果 | **部分可测/GAP**：超时/无进展会非成功终态；无持久记录、无 `UNCONFIRMED` | E1 观察非到达终态；E2 观察关闭后 IDLE/历史丢失；不称 formal unknown 已完成 |
| S0-T08 重复/迟到 | **现状可测，合同不满足**：重复 move 是覆盖旧 job，不去重；无稳定 ID | M4 记录当前语义，不把“最终到了”当重复安全通过 |
| S0-T09 合法观察视角 | 仅用操作者控制台的原版 NBT 读取；不新增玩家广播/观察接口 | 不证明玩家可见性/隐藏字段安全；仍需独立测试 |
| S0-T10 真实 Host 短场景 | **本轮未运行**；之前 S01-L 的 1971 条结束移动记录只作历史旁证 | §6 提供单 Actor 隔离专服方案；操作者控制台 C2 也不能替代真实玩家授权 C2 |

### 5.1 已有历史证据（不计作本轮结果）

仓库内 `evidence/field/s01l-field/suite/runs/n16-r1/20261225-132244-9a68e420/server.log`
保存了 S01-L 的真实 16 Actor 运行记录，例如 `:263` 有
`SKYLYN_MOVE actor=... target=... result=ARRIVED ... drive_ticks=8 ... distance=1.65`。
用仓库现有 `tools/movement_evidence.py` 只读汇总得到：1971 条结束记录，
1603 `ARRIVED`、345 `INSUFFICIENT_EVIDENCE`、22 `BLOCKED_RETRY_LIMIT`、1
`OUTSIDE_SCOPE`；零位移 ARRIVED 为 0。该工具明确说明**取消和在途 job 可能完全
不出现**，所以 1971 不是请求总数。

这只是既有真实路径的行为证据，不是 SKYM-03-D 的通过记录：S01-L 的
`build-receipt.json` 记源提交 `b95edf8...` 为 dirty、input digest 另记；S01-L
之后的 `d038953` 与当前 HEAD 的 `MoveSession.java` blob 相同，但这些不足以把历史
运行当成当前干净构建的 C2 证明。`SkyLynMod.java` 在这段历史之后只改过
SKYM-01/02 的 observe 分支。尤其是这些记录只显示 MoveSession 的结束日志，没有单独
证明 `/skylyn move` 命令入口被调用；它们证明的是历史自动运行使用的同一移动实现已
产生过实际完成记录，不能替代本方案对命令入口的验证。本轮不复用历史运行作为新验收。

## 6. 最小纵向验证方案（设计；本轮未执行）

### 6.1 可运行性与隔离条件

**环境上可以运行**：既有 SKYM-02 隔离专服已经在本机以同一
NeoForge 21.1.251 / Minecraft 1.21.1 / Java 21 环境独立启动成功（开发侧此前使用
离线 Gradle 8.10.2 构建）；只需 Minecraft 控制台，不需要客户端。该事实只证明环境
和启动办法可用，不证明当前设计文档提交或 `move` 验证已经通过。

执行时须另行建立全新隔离目录和全新世界（例如尚未存在的
`skym03-d-smoke-world`），只放由干净提交重新构建的 JAR，记录 JAR/源码 SHA-256；
使用一个**未占用**端口，不复制旧世界设置、不接触主树或正式世界。测试结束保存
世界和原始 stdout，正常 `stop` 并确认无残留 Java 进程。使用服务器控制台（其固有
permission 4）和 `execute store result`；没有玩家连接、`ops.json=[]`。真实玩家
客户端权限/断线仍为 `BLOCKED_ENVIRONMENT`。

### 6.2 固定初始窗口（新世界，仅原版命令）

下面坐标是建议值，执行时先核对命令输出，不把它们当作地形事实。用普通新世界即可，
不必更改规则/难度；所有构建只做在隔离世界：

```text
forceload add -16 -16 47 15
fill -2 199 -2 28 199 2 minecraft:stone
fill -2 200 -2 28 202 2 minecraft:air
difficulty peaceful
gamerule doMobSpawning false
gamerule doDaylightCycle false
gamerule doWeatherCycle false
time set noon
weather clear
summon skylyn_minecraft:actor 0.5 200 0.5 {PersistenceRequired:1b}
```

目标定为 `(24,200,0)`；actor 起点为 `(0.5,200,0.5)`。
`supported`：24² ≤ 32²、|dy|=0≤8；目标在加载列内，地面是实心石，无需跳/挖/放置。
**不要给这个 Actor 设 `NoAI:1b`**：本路径要由原生 MoveControl 驱动；空 goals 的
Actor 本来不会自主选择目标。只保留一个 Actor；非 Actor 对照用另一个原版生物单独
记录。角色 UUID、位置、`OnGround`、目标及操作者来源写进 manifest；不得只凭日志
文本“ARRIVED”定成功。

### 6.3 M1：正常闭环（首要验收）

1. 预制 `scoreboard objectives add skym03_result dummy`，把结果 holder 设为 `99`
   并读回 `99`。用 `execute store result score ... run skylyn move @e[type=skylyn_minecraft:actor,limit=1] 24 200 0`
   捕获**真实命令返回**；成功应为 1 并打印 `Move task assigned`。同时用原版
   `data get entity ... Pos` 和 `OnGround` 取起点，记录 UUID。
2. 在 actor 离目标尚远且状态 `ACTIVE` 时至少采样一次 `Pos`、`OnGround`、
   `move_status`。应有真实位移且尚未满足到达条件；如果第一次采样时已完成，说明
   采样没有覆盖进行中阶段，不能把它写成 T02b 证据。
3. 等到有界终态（2400 session ticks，约 120 s 服务器 tick；可用正常实时等待）。
   同时检查内部 `move_status=ARRIVED`、原始 `SKYLYN_MOVE ... result=ARRIVED` 日志，
   以及**独立**原版读数：`onGround=true`、blockPosition 为 `(24,200,0)`，
   `|x-24.5|<0.3`、`|z-0.5|<0.3`，且终点不同于起点。
4. 结果表必须分别写：
   `request_return=1`、`job_observed=ACTIVE`、`native_applied=NOT_EXPOSED`、
   `displacement_observed=true`、`internal_terminal=ARRIVED`、
   `independent_goal_observed=true`、`attribution=controlled single-actor fixture`。
   只有最后两个观察也成立，才在本测试范围内称“目标到达”；限于该控制世界的关联，
   不是一般世界的因果证明。
5. 可另核对目标/地板方块未变及 Actor UUID/health 未异常。“有移动且到达”不应写成
   “框架已完整实现 EffectObservation”。

### 6.4 M2：提前拒绝（必须与选择器/参数失败分开）

在干净 actor 上、分别以原版命令准备目标/上下文后，预设结果 score=99、读回 99，再
执行下列被包在 `execute store result score ...` 里的真实命令；每项期望 score=0，并
保存原始错误文本；失败后 `move_status` 应仍为 `IDLE`，没有 `SKYLYN_MOVE` 日志：

- **非 Actor**：先 `summon minecraft:armor_stand 2.5 200 0.5 {NoAI:1b,NoGravity:1b}`
  并确认 `@e[type=minecraft:armor_stand,limit=1]` 命中。命令形如：
  `execute store result score skym03_not_actor skym03_result run skylyn move @e[type=minecraft:armor_stand,limit=1] 24 200 0`。
- **跨维度 Actor（显式选中源实体）**：先在目标维度加载目标所在列
  （例如 `execute in minecraft:the_nether run forceload add -16 -16 47 15`），确认
  `if dimension minecraft:the_nether` 为真、`if entity @s` 为真，再执行：
  `execute as @e[type=skylyn_minecraft:actor,limit=1] in minecraft:the_nether store result score skym03_wrong_dimension skym03_result run skylyn move @s 24 200 0`。
  用 `@s` 确保选中的是源 Actor；目标在 nether 已加载，排除“目标未加载”的误判。
- **超出支持范围**：同一维度、已加载的 actor 对 `(0,209,0)` 执行 move；`|dy|=9>8`。
  这个回退必须发生在处理器里，而不是目标解析阶段。若改用“未加载目标”或非法坐标，
  记作原版参数错误，单列且不能算作本项通过。

三项均应由同一处理器返回 0 并显示通用失败文本。它证明现有拒绝路径；不证明原因
已按规则/能力/可用性分类。随后在同一新世界做 M1 成功请求，可补强“没有永久破坏
会话”的观察，但这不等于证明所有副作用都不存在。

### 6.5 M3：在途停止/接管，不是回滚

另起干净 actor/世界。发一次成功 M1 式 move；等原版 `Pos` 已从起点移动、但仍明显
未到目标且 `move_status=ACTIVE` 时，执行
`execute store result score ... run skylyn stop @e[type=skylyn_minecraft:actor,limit=1]`。
记录：stop 返回 1、随后 `move_status=STOPPED`；按 10–20 tick 间隔继续读原版
`Pos/Motion`，确认没有继续被驱动的位移（允许原生物理制动/重力尾迹），未到目标，
之后不再出现该 job 的 `ARRIVED`/`SKYLYN_MOVE` 完成日志。已发生的位移保留。
这是**操作者显式停止**，不是“玩家 grant 被撤”证据；源码显示的授权差距仍见 §3.5。

### 6.6 M4：同请求重复（预期是覆盖，不是去重）

另起干净 actor/世界。先发一次到 `(24,200,0)` 的合法 move，看到真实位移和
`ACTIVE` 后、到达前，再发**同一命令**一次，并分别捕获两次真实返回。当前实现预期
两次都为 1；第二次先把旧 job `stop` 再从当前实际位置启新 job。只有最后一个 job
会被 `status/日志` 跟踪；旧 job 可以没有 `SKYLYN_MOVE` 行，已走位移不回滚，无
operation ID 能区分这两次请求。到目标后的 `ARRIVED` 不能证明“同一请求只执行一次”。
本项只记录现状，不把 S0-T08 写成通过。

### 6.7 E1/E2：可选的第二阶段（不放入第一轮必跑）

- **E1 已接纳但到不了**：用原版方块把 actor 封在 1×1、两格高的空气小室，再指定
  室外 24 格内的合法已加载目标。记录命令接纳返回（预期 1）与内部
  `ACTIVE`，然后等待非 ARRIVED 终态和原版未到达状态。终态可能是
  `INSUFFICIENT_EVIDENCE`/`NOT_FOUND`/`BUDGET_EXHAUSTED`/超时等，按实际记录，
  不能预先指定一个原因；若 cutoff 时仍 ACTIVE，只能写 in-flight，不能写失败或成功。
  它证明“已接纳但未完成”，仍不提供 Applied。
- **E2 关闭时结果丢失**：在 M1 进行中（已移动但未到达）执行正常 server `stop`；保存
  世界并重启。预期旧 job 不恢复，重启后 `move_status=IDLE`，旧请求没有完成日志/
  持久 ID；原版位置留在中间。记录为 `UNKNOWN_HISTORY_LOST` 而不是成功或“未执行”。
  这需要明确授权另起一次服务器生命周期，不能混进第一轮 M1 的 PASS。

### 6.8 证据格式与判据

建议外部执行器（不放进生产工程）保留：

- `manifest`：源码 commit/tree/干净状态、JAR SHA-256、服务器与 Java 版本、世界 seed/
  配置/端口、目标/起点、是否只有控制台（无玩家）、预先声明的判定。
- `commands.jsonl`：序号、UTC/本地时间、真实发送命令、原样 stdout 命中行、每个
  score holder 的 `99→实际值`、`move_status` 原样读数、`data get` 原样读数。
- 原始 `server-stdout.log`/`latest.log`：保留完整 `SKYLYN_MOVE` 和错误行，
  不能用正则匹配成功文本代替原始输出留存。
- `result`：逐项填写状态表和 §6 的判定，明确未暴露/未运行/被环境阻塞的项。
  日志行、内部状态和原版观察分别有来源路径；本地给命令/操作取的关联 ID 只能是
  测试侧引用，不能称 Host operation id。

异常/超时规则：命令结果/score 读不到、目标读取失败、执行窗口不足、日志被截断
都记 `UNKNOWN/INCOMPLETE`，不填 0 或成功。目标位置每次用原版读数计算，不能拿
`SKYLYN_MOVE distance` 替代坐标检查。重复/并发执行不产生去重保证。

## 7. 既有回归、权限与范围保持

- 本提交只新增本文件，不触碰 `ObservationExecution.java`、`WorldObservation`、
  `SkyLynMod` 的 observe 分支、权限声明、MoveSession 或测试。SKYM-01 的 5 个
  unittest/13 Java 场景与 SKYM-02 的 3 个 unittest、固定 `REJECTED` 合同全部保持；
  基线 `86a5467` 的门禁结果是 Core 182/182、Python 177/177、host build/JAR PASS。
- 后续若获准新增 M1–M4 测试，只能放外部验证目录或另行列明授权；不得把测试用
  operator permission 4、强制命令、`data get` 或 fixture 当成普通玩家权限/新增 API。
  标准 Minecraft 综合实机仍是固定 16 Actor，不能以本单 Actor 短 smoke 替代。
- 不新增权限、不绕过原版权限/规则、不操纵正式世界；新世界只由隔离专服使用，结束后
  正常保存并记录清理。真实客户端、真实玩家权限撤销/断线仍 `BLOCKED_ENVIRONMENT`。

## 8. 待决问题与最小实施提案（均未实施）

以下问题会改变“能否称正式 S0”，但不阻塞先做 §6 的**操作者命令基线**。

| 编号 | 待决问题 | 推荐 | 若不这样决定的后果/需要的工作 |
|---|---|---|---|
| Q1 | Minecraft 这一轮是否只验收操作者 `/skylyn move` 闭环，还是要声称玩家授权 S0？ | 只称**operator-command baseline**；玩家授权要另立任务 | 若直接称 S0，目前没有 sponsor/generation/commit-before-revoke 的真实路径，证据不成立 |
| Q2 | 是否要求原生 `Applied` 和稳定 `operation_id`？ | 本轮不伪造；明确 `Applied=NOT_EXPOSED`、无 id。先按 M1 的双源观察做 | 若要求，需要最小观测接口/回执提案并新授权；不能把 `return1` 或 `ACTIVE` 改名 |
| Q3 | 当前 `/skylyn stop` 的操作者接管能否暂代 S0-T04 的撤权证据？ | 只命名为 operator stop，不能称 grant 撤销 | 玩家 grant/epoch/控制端口及权限频繁变更的语义，需先定义 real player 入口，当前无客户端 |
| Q4 | 超时/关闭后的结果必须显式 `UNKNOWN` 并持久查询吗？ | 本轮把“历史丢失”列为缺口，E2 另做 | 持久账本/重启恢复超出本次范围，需新授权与设计；不能仅凭 `BLOCKED`/`IDLE` 当完整未知合同 |
| Q5 | 是否要在后续修正 `move` 未检查 `start` 返回值？ | 先用 M1 观察，不先改；有真实的 false-success 证据再最小提案 | 改 `MoveSession.assign` 或其它调用者会涉及既有行为，必须独立变更+回归 |
| Q6 | E1/E2 是否纳入下一轮必跑？ | M1–M4 已覆盖主要正向/拒绝/停止/重复；E1/E2 作为第二阶段 | 会延长运行时间和增加服务器重启操作，不应把它们当本轮设计阶段已完成 |

**最小接口提案 P-1（只提案，未批准、未写代码）**：若 Q1/Q2 决定要更接近正式 S0，
优先在现有命令/`MoveSession` 上加一层最小的**提交绑定与只读结果描述**，不建新调度器：
为一次 move job 配一个仅在内存中的 operation UUID、命令来源身份（玩家 UUID 或显式
console 标识）、当时权限/授权依据、actor UUID、起点 tick 和目标；`move` 的返回文本
或独立只读查询能给出该 UUID 的真实接纳/终止状态；`start` 失败不再返回成功；
每次 drive 前按当前权限/显式撤销状态复核。无玩家来源的 console job 只能标为
operator path，不能声称 player grant。原生 `Applied` 若无可核对的原生回执，就继续
声明不支持；不改 `MoveControl` 语义来伪造它。这个提案涉及授权行为和对外命令
输出/状态接口，必须先取得维护者/lead 的明确授权，并明确它与既有 settlement/
`stopTasks` 的关系，不能在 SKYM-03-D 设计任务中顺手实现。

若上述接口都不获批准，§6 仍能提供真实、有限、可复核的操作者移动闭环证据；它
不满足的合同项留在 §4–§5 的 GAP/BLOCKED 栏，不以“已经研究过”冒充完成。

## 9. 建议的下一检查点

1. 先由 `lead`/维护者确认 Q1/Q2 的范围措辞，以及是否批准把这些待决项保持为缺口。
2. 若只批准现有行为验证：在全新隔离环境按 §6 跑 M1–M4（可选 E1/E2），每轮只报
   实际命令返回、内部状态、原版位置观察和原始日志；把玩家授权项明确写
   `BLOCKED_ENVIRONMENT`。
3. 若要求正式 S0：先接受 P-1 的范围和授权审查，再另立 implementation task；本文件
   不包含其代码或承诺。

本轮完成的是 C0 源码映射和验证设计，不是 C1/C2 结果，也不是合并进 master 的权限。
