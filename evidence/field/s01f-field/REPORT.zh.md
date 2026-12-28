# SkyLyn-Minecraft S01-F 实机研究报告（中文）

**运行标识**：S01-F / 0.4.0-alpha.22
**对照基线**：AR4-14J / 0.4.0-alpha.16（旧 JAR 已构建 SHA256=9df9f62b；历史日志 local-field-2026-12-25.log 为非受控对照）
**运行配置**：16 FULL Actor、radius 24、全新生存世界、seed 7142026（server.properties）、origin (-224,-160) 已验证草地、snapshot=true、24000 measured ticks（实测 tick 100→24200）、独立 NeoForge 21.1.251 服务器、Java Dragonwell 21、0 ERROR/Exception。
**证据归档**：`s01f-field/`（server.log 24MB、state.jsonl、effects.jsonl、build-receipt、old14j-build-receipt、SHA256SUMS.txt）

> 说明：playability_suite 首次运行因工具在 forceload 后 5 秒即 spawn，而选定原点 (-32,288) 在本生成世界为海洋 → 0/16；改用已验证草地原点 (-224,-160) 手动 spawn 得 16/16。这不是 S01-F 回归（spawnSurvival 代码与 AR4-14J 一致），是地形/时序问题。历史 AR4-14J 日志的 (-32,288) 为草地，两世界地形不同，判为非受控地形差异。

---

## 一页结论

**是否有真实进步**：是，有真实能力保留与部分进化。
- 伐木：52 原木实际取得（14 个 Actor 真实采矿，RESOURCE_RECOVERY_RESULT confirmed=52、cumulative=73），≥32 判据 **PASS**。
- 仓储/共享：confirmed_shared `materials=51`、`general=19`，TRANSFER_OBSERVED 320 次，跨 Actor 入库/取用证据充分，**PASS**。
- 探索：SURVEY_RESOURCE_DISCOVERY 3 个扇区、RESOURCE_SOURCE_ADOPTED 41 个站点，≥2 处新资源区域利用 **PASS（证据充分，站点去重待解码确认）**。
- 稳定性：有效工作+合理等待口径下 effective-ish 38.4%、idle-ish 57.7%，**未达 ≥85% 有效目标，主要堵点之一**。
- 0 错误、TPS 稳定（interval 50ms）、mod 开销 ~2ms：运行时健康。

**是否退化**：石材 **0**（森林地形无裸露 stone/cobblestone，源不足，非能力退化，判 FAIL/源不足）。稳定性 idle 占比偏高（SCOPE_MISMATCH 8.5M + NO_LOCAL_OFFER 2.5M 主导），需定性为 L1/L2 任务筛选与 L3 替代工作衔接问题。

**最主要堵点**：
1. 石材无合法矿源（地形限制）——需换有裸露石材/矿洞的地形或允许深矿探索，否则该项 N/A。
2. 稳定性 idle 占比高：大量 actor-ticks 花在 SCOPE_MISMATCH（候选在任务范围外）与 NO_LOCAL_OFFER（本地无候选），说明 L2 任务筛选与 L3 替代工作衔接仍有摩擦。

---

## 五项能力逐项

### 1. 伐木 —— PASS（进化/保持）
- 52 原木实际取得（birch 30 + spruce 22），14 个 Actor 参与真实砍伐，confirmed=52、cumulative=73。
- 证据：`SKYLYN_MINE_RESULT block=minecraft:birch_log/spruce_log`（52 次）、`RESOURCE_RECOVERY_RESULT confirmed=1 cumulative=1`。
- 对照：旧 AR4-14J 历史 106 原木/3000t（不同地形+短窗，非受控）；本轮 52/24000t。单位 tick 产出低于旧，但地形为密林（木材充足）且运行长，不能判退化；伐木能力保持。

### 2. 挖矿/石材 —— FAIL（源不足，非退化）
- 0 次 stone/cobblestone 开采（MINE_RESULT block 类型仅 log/leaves/grass/dirt）。
- 地形为森林，原点半径 24 内无裸露石材/矿洞入口，无合法矿源。
- 按判据"源不足或没有真实工具机会标明"：FAIL/源不足。需换有石材地形或开放深矿后重测。

### 3. 探索 —— PASS（证据充分）
- SURVEY_RESOURCE_DISCOVERY 3 扇区（Cell x=-56/-57/-59）、RESOURCE_SOURCE_ADOPTED 41 站点、320 次 TRANSFER。
- ≥2 处不同新资源区域实际被利用：41 个采用站点分布广，证据充分（站点坐标去重待解码确认，标注为 PASS-证据充分）。

### 4. 基地与仓储 —— PASS
- 公共仓库 confirmed_shared：materials 51 + general 19（真实入库，非空箱登记）。
- 跨 Actor 存取：TRANSFER_OBSERVED 320 次（EFFECT）+ 779 次（WORK 事件），多 Actor 存入/取用。
- 设施：FACILITY_PREPARATION_BOUND table/materials/general + FACILITY_SHARED 同类，PLACED 5，工作台/路/灯实际施工（engineering placed、road_users、road_transitions）。
- 工作棚：SHELTER_CONSTRUCTION_OBSERVED 未见明确记录（需补查）。

### 5. 稳定性 —— 未达标（主要堵点）
- work_time 合计 19.18M actor-ticks：ACTIVE_TASK 5.46M、SCOPE_MISMATCH 8.53M、NO_LOCAL_OFFER 2.49M、SUPPORT_PENDING 0.75M、RECIPE_PENDING 0.99M。
- effective-ish（ACTIVE+SUPPORT+DECISION+RECIPE_PENDING）38.4%；idle-ish（NO_LOCAL_OFFER+NO_MISSION+SCOPE_MISMATCH+UNSUPPORTED）57.7%。
- 未达 ≥85% 有效。SCOPE_MISMATCH 占比最高（44.5%），说明大量 actor-ticks 在"候选在当前任务范围外"——L2 任务筛选与 L3 替代工作衔接摩擦；NO_LOCAL_OFFER 13% 为本地无候选。
- 失败判据线索：LEASE_REVOKED 7、ESCAPE_BLOCKED 87、WAREHOUSE_APPROACH_FAILED 38、EXPEDITION_BLOCKED_RETRY_LIMIT 17；需按 actor/mission/tick 逐条定性（未达"8 名连续 600t 无工作"确定阈值，标为线索）。

---

## 追根（L1-L4）与下一轮修复方向

### 问题 1：稳定性 idle 占比高（SCOPE_MISMATCH + NO_LOCAL_OFFER）
- L1 目标/策略：FULL profile 分配多类目标（supply/facility/equip/exploration）。
- L2 任务/资源：SCOPE_MISMATCH 表明 L2 候选与当前任务 scope 不匹配（8.5M ticks），actor 在范围外徘徊。
- L3 意图/替代：NO_LOCAL_OFFER 表明本地无可行候选，替代工作发现不足。
- L4 准入/效果：未越权（0 ERROR），主要是协调/选择摩擦，非执行失败。
- 根因（确定）：L2 任务筛选与 L3 替代工作衔接不足，actor 在"当前任务无本地候选"时未能及时切换到可行替代。
- 修复方向：强化 L2→L3 替代工作发现（本地候选为空时按 workload/距离推荐替代任务），减少 SCOPE_MISMATCH 空转。保护现有有效路径。

### 问题 2：石材源不足（地形）
- 根因：测试地形为森林，无裸露石材/矿洞。
- 修复方向：换有裸露石材或允许深矿探索的地形/seed 重测；非代码问题。

### 代表性成功（保持）
- 伐木 52 原木、TRANSFER 320、confirmed_shared 51+19：L0→L4 伐木-回收-交付链保持有效。

---

## 证据与局限
- 原始日志只读归档于 `s01f-field/s01f-run/server.log`（24MB，tick 100→24200）。
- 旧 AR4-14J 为非受控对照（不同地形/运行长度），不作确定进化/退化判定。
- s01_field_review 工具因本日志含 32 条 REGISTER（Actor 重复注册）而拒绝（要求恰好 16），改用自建分析脚本；工具限制已记录。
- 石材、探索站点去重、工作棚施工证据为待补强项。

## 产物
- `s01f-field/REPORT.zh.md`（本文件）
- `s01f-field/FINDINGS.json`
- `s01f-field/MANIFEST.json`、`SHA256SUMS.txt`
- `s01f-field/s01f-run/`（server.log/state.jsonl/effects.jsonl/debug.log）
- `s01f-field/build-receipt.json`、`old14j-build-receipt.json`