# SkyLyn-Minecraft S01-L 实机研究报告（中文）

**运行标识**：S01-L / 0.4.0-alpha.28（原生 Tick Sprint 模式）
**对照基线**：S01-G / 0.4.0-alpha.23（同 seed 19970823、非受控历史对照；sprint 与 realtime 分开标注）
**运行配置**：固定 seed 19970823、世界默认出生点（origin_mode=world_spawn，实际 origin 0,64,288）、16 FULL Actor、radius 24、24000 measured ticks（实测 server tick 200→24200，241 个完整采样，missing/extra ticks 均为空）、空初始库存、正常生存、snapshot=true、独立 NeoForge 21.1.251 服务器、Java Dragonwell 21、0 ERROR/Exception。
**sprint 证据**：`tick sprint 24200t` 控制台直写，sprint 完成 344 TPS（2.90ms/tick），无需 OP/玩家登录；world_tick 111 与 server_tick 24200 分离记录。
**证据归档**：`s01l-field/`（server.log 33MB、state.jsonl、effects、measurement.log、field-review.json、acceptance-review.json、build-receipt、evidence.zip）

> 说明：本机 Gradle wrapper 为 8.10.2、NeoForge 21.1.251（L-EXECUTOR 期望 8.12.1/21.1.200，实际环境版本已记录，未强行升级）。sprint 加速模拟时间，非改随机刻/规则；wall-clock 约 70 秒达成 24000 ticks。

---

## 一页结论

**是否有真实进步**：是，S01-L 在生存、农业、伐木、石材、仓储、探索上相对 S01-G 保持/进化，且首次用 sprint 完成完整 24000 measured ticks 窗口（0 死亡）。

- **生存**：0 死亡 / 0 复活（原始日志 ACTOR_DEATH=0、SKYLYN_RESPAWN=0）。末态 16 Actor 全部 health=2.0、hunger=0——饥饿 2HP 下限保持。**进化/保持**。
- **农业（本轮新增 H）**：CULTIVATE 2472、FARM 1726、土壤切割 163、麦种入库（wheat_seeds deposited/withdrawn 各 1）——自然水源农业真实发生。**进化**。
- 伐木：任务边界原木下界 81（开采 101），craft gains oak_planks 188、stick 72、wooden_pickaxe 15、wooden_hoe 9。**保持/进化**。
- 石材：任务边界石材下界 5（开采 10，cobblestone 确认入库 5）——海边自挖受限（MINE_CONDITION_BLOCKED 33）。**进化（受限）**。
- 仓储/共享：matched TRANSFER 277、confirmed_shared materials 86 + general 66、跨 Actor 存取（stick/oak_log/birch_log/birch_planks/oak_planks/wheat_seeds 等 donor→recipient 对）。**进化**。
- 探索：RESOURCE_SOURCE_ADOPTED oak_log 74、birch_log 6、cobblestone 15。**保持**。
- 稳定性：effective 42.3%、idle 53.7%（SCOPE_MISMATCH 44% 主导）——**未达 ≥85%**。
- 运行时：0 错误、241 PERF 采样、mod 开销 ~2.6ms、sprint 344 TPS。

**是否退化**：无能力退化。末态 16/16 存活（0 死亡）。

**最主要堵点**：
1. 稳定性 idle 53.7%：SCOPE_MISMATCH 169484 actor-ticks（44%）主导——L2 任务筛选与 L3 替代工作衔接摩擦持续。
2. 海边自挖：MINE_CONDITION_BLOCKED 33（surface=air/无 own_floor/邻接水）——地形限制。

---

## 五项能力逐项（对照 S01-G，非受控；sprint/realtime 分开）

### 1. 生存机制 —— 保持（进化核心延续）
- 0 死亡 / 0 复活。末态全 2.0HP/饥饿0。复活链未触发（UNTESTED）。

### 2. 农业（新增） —— 进化
- CULTIVATE 2472、FARM 1726、土壤切割 163、麦种真实入库。自然水源农业发生。

### 3. 伐木 —— 保持/进化
- 原木下界 81（开采 101），craft gains planks 252、stick 72、pickaxe 15、hoe 9。

### 4. 挖矿/石材 —— 进化（受限）
- 石材下界 5（开采 10，cobblestone 确认入库 5）。MINE_CONDITION_BLOCKED 33（海边 surface=air/无地板）。

### 5. 探索 —— 保持
- RESOURCE_SOURCE_ADOPTED oak_log 74、birch_log 6、cobblestone 15。

### 6. 基地与仓储 —— 进化
- confirmed_shared materials 86 + general 66。matched TRANSFER 277。跨 Actor 存取（多 donor→recipient 对）。
- facilities 3、warehouses 2。

### 稳定性 —— 未达标
- effective 42.3%（ACTIVE 123340 + SUPPORT 31672 + DECISION 2514 + RECIPE 5067）/ 384000。
- idle 53.7%（SCOPE_MISMATCH 169484 + NO_LOCAL_OFFER 36752 + UNSUPPORTED 186）。
- SCOPE_MISMATCH 44% 主导，未达 ≥85%。

---

## 追根（L1-L4）与下一轮修复

### 问题 1：稳定性 idle 53.7%
- L2 任务筛选与 L3 替代工作衔接摩擦（SCOPE_MISMATCH 169484），无使命 Actor 候选 scopes={} 未采用。
- 修复：本地候选空/范围外时按 workload/距离推荐替代任务。

### 问题 2：海边自挖受限
- MINE_CONDITION_BLOCKED 33（surface=air/无 own_floor/邻接水）。
- 修复：换有矿洞地形或开放合法地下通道；非代码退化。

---

## 证据与局限
- 原始日志只读归档 `s01l-field/suite/runs/n16-r1/.../server.log`（33MB，tick 200→24200）。
- S01-G 为非受控对照（realtime vs sprint 不同模式），不作确定因果。
- sprint 模式墙钟约 70 秒达成 24000 ticks；与 realtime 版本成绩不直接比较。
- 石材、海边自挖、复活链为受限/UNTESTED 项。

## 产物
- `s01l-field/REPORT.zh.md`、`FINDINGS.json`、`MANIFEST.json`、`SHA256SUMS.txt`
- `s01l-field/suite/`（server.log/state/effects/measurement/acceptance-review/field-review/build-receipt/evidence.zip）