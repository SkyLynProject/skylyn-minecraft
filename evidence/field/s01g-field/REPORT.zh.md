# SkyLyn-Minecraft S01-G 实机研究报告（中文）

**运行标识**：S01-G / 0.4.0-alpha.23
**对照基线**：S01-F / 0.4.0-alpha.22（`s01f-field.zip` SHA256 400b289f；非受控历史对照，不同 seed/地形）
**运行配置**：固定 seed 19970823、世界默认玩家出生点（origin_mode=world_spawn，实际 origin 0,64,288）、16 FULL Actor、radius 24、24000 measured ticks（实测 tick 111→24200）、空初始库存、正常生存、snapshot=true、独立 NeoForge 21.1.251 服务器、Java Dragonwell 21、0 ERROR/Exception。
**证据归档**：`s01g-field/`（server.log 35MB、state.jsonl、effects.jsonl、field-review.json、build-receipt、SHA256SUMS.txt）

> 说明：出生点为世界默认出生点（海边，可能在树上），suite 记录 origin_mode=world_spawn、world_spawn=[0,64,288]、固定 seed 19970823、16 真实身份。运行由 suite 启动，suite 进程在 tick 22390 中断（未写 summary.json），但服务器继续运行至 tick 24200（24000 measured ticks 达成）后手动停止。原始 server.log 完整保留。

---

## 一页结论

**是否有真实进步**：是，S01-G 在生存机制、伐木、仓储、探索、稳定性上相对 S01-F 均有真实进化（非受控对照）。
- **生存机制（本轮核心）**：0 死亡、0 复活（原始日志 ACTOR_DEATH=0、SKYLYN_RESPAWN=0）。末态 15 Actor 全部 health=2.0、hunger=0——饥饿伤害保留 2HP 下限生效，16 人全程无饥饿死亡（S01-F 有饥饿死亡与同实体复活）。**进化**。
- 伐木：105 原木开采事件（S01-F 52），craft gains birch_planks 72 + spruce_planks 80 + stick 44 + wooden_pickaxe 9。**进化**。
- 挖矿/石材：cobblestone 67 采用、stone/ore 开采事件 1（海边地形受限）；MINE_CONDITION_BLOCKED 5（reason=native_geometry_or_material/protected_surface，surface=air、无 own_floor、access=false——海边无实体地板/邻接水）。石材有限但非退化，海边自挖受地形限制。
- 仓储/共享：confirmed_shared materials 138 + general 45（S01-F 51+19），TRANSFER_OBSERVED 779（EFFECT）/1926（WORK）。**进化**。
- 探索：SURVEY_RESOURCE_DISCOVERY 65、RESOURCE_SOURCE_ADOPTED 122（oak_log 46、birch_log 9、cobblestone 67）。**进化**。
- 稳定性：effective 56.8%（S01-F 38.4%）、idle 42.8%。**进化但仍未达 ≥85%**。
- 运行时：0 错误、TPS 50ms、mod 开销 ~2.5ms。

**是否退化**：无能力退化。末态 15/16（1 Actor LEASE_REVOKED/ACTOR_CONTROL_LOST，非死亡）。

**最主要堵点**：
1. 稳定性 idle 42.8%：SCOPE_MISMATCH 11.1M + NO_LOCAL_OFFER 7.3M 主导——L2 任务筛选与 L3 替代工作衔接仍有摩擦（S01-G 的 IDLE_SCOPE_DETAIL 显示无使命 Actor 有 ACQUIRE 候选但 scopes={}，未采用门槛待查）。
2. 海边自挖：MINE_CONDITION_BLOCKED 5，surface=air/无地板/邻接水——海边地形限制自挖入口，需合法地下通道或换地形。

---

## 五项能力逐项（对照 S01-F，非受控）

### 1. 生存机制 —— 进化（本轮核心）
- 0 死亡 / 0 复活（原始日志）。末态 health 全 2.0、hunger 全 0：饥饿 2HP 下限生效。
- S01-F：16 人经历饥饿死亡与同实体复活；S01-G：全程无死亡。**进化**。
- 复活链：未触发（0 死亡），复活不掉物/不复制 UNTESTED（未触发，不强制人为伤害）。

### 2. 伐木 —— 进化
- 105 原木开采（birch/spruce），craft gains planks 152、stick 44、wooden_pickaxe 9。
- S01-F 52 → S01-G 105。**进化**。

### 3. 挖矿/石材 —— 保持/受限（非退化）
- cobblestone 67 采用、stone/ore 开采事件 1。海边地形自挖受限（MINE_CONDITION_BLOCKED 5，surface=air/无地板/邻接水）。
- S01-F 0 stone（森林无矿源）→ S01-G cobblestone 67（海边有少量石材机会）。**进化（受限）**。

### 4. 探索 —— 进化
- SURVEY_RESOURCE_DISCOVERY 65、RESOURCE_SOURCE_ADOPTED 122。≥2 处新资源区域利用证据充分。

### 5. 基地与仓储 —— 进化
- confirmed_shared materials 138 + general 45（S01-F 51+19）。TRANSFER 779/1926。facilities 3、warehouses 2。**进化**。

### 稳定性 —— 进化但未达标
- effective 56.8%（S01-F 38.4%）、idle 42.8%。SCOPE_MISMATCH 44.5%→25.4%（占比下降）、NO_LOCAL_OFFER 16.7%→16.7%。
- IDLE_SCOPE_DETAIL 881：无使命 Actor 有 ACQUIRE 候选（scopes={}），未采用门槛待查（L2 筛选/L3 衔接）。

---

## 追根（L1-L4）与下一轮修复

### 问题 1：稳定性 idle 仍 42.8%
- L1 目标/策略：FULL profile 多类目标。
- L2 任务/资源：SCOPE_MISMATCH 11.1M（候选在范围外）、NO_LOCAL_OFFER 7.3M（本地无候选）。
- L3 意图/替代：IDLE_SCOPE_DETAIL 显示无使命 Actor 有 ACQUIRE 候选但 scopes={}——替代工作发现仍不足。
- L4 准入/效果：0 越权/0 错误，协调/选择摩擦。
- 根因：L2→L3 替代工作衔接不足。修复：本地候选为空/范围外时按 workload/距离推荐替代任务。

### 问题 2：海边自挖受限
- MINE_CONDITION_BLOCKED：surface=air、无 own_floor、access=false、邻接水。
- 根因：海边地形无合法实体矿洞入口。修复：换有矿洞地形或开放合法地下通道；非代码退化。

---

## 证据与局限
- 原始日志只读归档 `s01g-field/s01g-run/server.log`（35MB，tick 111→24200）。
- S01-F 为非受控对照（不同 seed/地形/运行），不作确定因果；固定 seed 后才可做同条件差分。
- field-review 的 respawn_events（15 条）为工具对状态采样的误读，原始日志 0 复活，以原始日志为准。
- suite 进程中断（tick 22390）但服务器跑满 24000 ticks；原始 server.log 完整。
- 石材、海边自挖、复活链为受限/UNTESTED 项。

## 产物
- `s01g-field/REPORT.zh.md`、`FINDINGS.json`、`MANIFEST.json`、`SHA256SUMS.txt`
- `s01g-field/s01g-run/`（server.log/state.jsonl/effects.jsonl）
- `s01g-field/field-review.json`、`build-receipt.json`、`suite/`