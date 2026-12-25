# SkyLyn-Minecraft S01-M 实机研究报告（中文）

**运行标识**：S01-M / 0.4.0-alpha.29（原生 Tick Sprint 模式）
**对照基线**：S01-L / 0.4.0-alpha.28（同 seed 19970823、sprint 同模式、非受控历史对照）
**运行配置**：固定 seed 19970823、世界默认出生点（origin_mode=world_spawn，实际 origin 0,64,288）、16 FULL Actor、radius 24、24000 measured ticks（实测 server tick 200→24200，241 个完整采样，missing/extra ticks 均空）、空初始库存、正常生存、snapshot=true、独立 NeoForge 服务器、Java Dragonwell 21、0 ERROR/Exception。
**sprint 证据**：`tick sprint 24200t` 控制台直写，sprint 完成 363 TPS（2.75ms/tick），无需 OP。
**版本差额（如实报告）**：M 项目声明 NeoForge 21.1.200 / Gradle wrapper 8.10.2；实际运行模板 NeoForge 21.1.251（与 L 同模板）。M 构建 JAR SHA256 df3e6cdf；suite 运行 manifest JAR SHA256 0b07017b（suite 独占构建回执，三方一致见 run-build-receipt.json）。
**证据归档**：`s01m-field/`（server.log 36MB、state.jsonl、effects、measurement.log、field-review.json、acceptance-review.json、build-receipt、run-build-receipt、evidence.zip）

---

## 一页结论

**是否有真实进步**：是，S01-M 在石材、仓储、探索、稳定性上相对 S01-L 进化；农业农床/种植仍未实际发生（如实报告）。

- **生存**：0 死亡 / 0 复活。末态 16 Actor 全部 health=2.0、hunger=0——饥饿 2HP 下限保持。**进化/保持**。
- **石材（显著进化）**：开采 37（L 10），任务边界石材下界 21（L 5），cobblestone 确认入库 21（L 5），stone_pickaxe 1（石镐升级）。**进化**。
- 伐木：任务边界原木下界 98（开采 122，L 81/101），craft gains oak_planks 156、stick 76、wooden_pickaxe 14、wooden_hoe 9。**进化**。
- **农业（未实际发生，如实报告）**：FARM_BED_OBSERVED 0、PLOT_TILLED 0、PLOT_PLANTED 0、CROP_MATURE 0——农床/耕地/种植未实际发生（M-README 预警 L 真实农田0，M 农床位置实际成立才绑定，本运行 0）。wheat_seeds deposited 4 / withdrawn 4（麦种共享，非种植收获）。HARVEST 8、EAT 797（进食事件，真实食物恢复 UNTESTED）。**证据不足/未实际发生**。
- 仓储/共享：matched TRANSFER 383（EFFECT）/922（WORK），confirmed_shared materials 102 + general 126 + minerals 9（L 86+66），跨 Actor 存取（cobblestone/oak_log/planks/stick/wheat_seeds 等）。**进化**。
- 探索：RESOURCE_SOURCE_ADOPTED oak_log 47、birch_log 7、cobblestone 35、coal 2。**进化**。
- 稳定性：effective 54.6%（L 42.3%）、idle 44.8%。**进化但仍未达 ≥85%**。
- 运行时：0 错误、241 PERF 采样、mod 开销 ~2.5ms、sprint 363 TPS。

**是否退化**：无能力退化。末态 16/16 存活（0 死亡）。

**最主要堵点**：
1. 农业农床/耕地/种植 0——农床位置未实际成立（M 的农床形成逻辑未触发），需查 CULTIVATE 绑定门槛。
2. 稳定性 idle 44.8%：SCOPE_MISMATCH + NO_LOCAL_OFFER 主导——L2 任务筛选与 L3 替代工作衔接摩擦持续。

---

## 五项能力逐项（对照 S01-L，非受控；sprint 同模式）

### 1. 生存机制 —— 保持（进化核心延续）
- 0 死亡 / 0 复活。末态全 2.0HP/饥饿0。复活链未触发（UNTESTED）。

### 2. 农业 —— 证据不足（农床/种植未实际发生）
- FARM_BED_OBSERVED 0、PLOT_TILLED 0、PLOT_PLANTED 0、CROP_MATURE 0。
- wheat_seeds deposited 4 / withdrawn 4（共享，非种植）。HARVEST 8、EAT 797。
- M-README 预警 L 真实农田0；M 农床位置实际成立才绑定 CULTIVATE，本运行农床 0——未实际发生，如实报告，非"农业已成功"。

### 3. 伐木 —— 进化
- 原木下界 98（开采 122），craft gains planks 228、stick 76、pickaxe 14、hoe 9。

### 4. 挖矿/石材 —— 显著进化
- 石材下界 21（开采 37，cobblestone 确认入库 21），stone_pickaxe 1，coal_ore 1 开采。
- L 石材下界 5 → M 21。**显著进化**。

### 5. 探索 —— 进化
- RESOURCE_SOURCE_ADOPTED oak_log 47、birch_log 7、cobblestone 35、coal 2。

### 6. 基地与仓储 —— 进化
- confirmed_shared materials 102 + general 126 + minerals 9（L 86+66）。matched TRANSFER 383。跨 Actor 存取。

### 稳定性 —— 进化但未达标
- effective 54.6%（L 42.3%）、idle 44.8%。SCOPE_MISMATCH + NO_LOCAL_OFFER 主导。

---

## 追根（L1-L4）与下一轮修复

### 问题 1：农业农床/种植 0
- M 农床形成逻辑（已观察邻水空格提单格泥土农床）未触发——FARM_BED_OBSERVED 0。
- 待验证假设：CULTIVATE 绑定门槛（携种/锄者缺合法农地）未满足，或农床位置候选未实际成立。
- 区分实验：记录 CULTIVATE 事件实际 offers/候选门槛（IDLE_SCOPE_DETAIL），确认农床位置是否被提出但未消耗泥土。

### 问题 2：稳定性 idle 44.8%
- L2 任务筛选与 L3 替代工作衔接摩擦（SCOPE_MISMATCH + NO_LOCAL_OFFER）。
- 修复：本地候选空/范围外时按 workload/距离推荐替代任务。

---

## 证据与局限
- 原始日志只读归档 `s01m-field/suite/runs/n16-r1/.../server.log`（36MB，tick 200→24200）。
- S01-L 为非受控对照（不同运行），不作确定因果。
- sprint 模式与 realtime 版本成绩不直接比较；M 与 L 同 sprint 模式。
- 农业农床/种植、复活链、真实食物恢复为未实际发生/UNTESTED 项。

## 产物
- `s01m-field/REPORT.zh.md`、`FINDINGS.json`、`MANIFEST.json`、`SHA256SUMS.txt`
- `s01m-field/suite/`（server.log/state/effects/measurement/acceptance-review/field-review/build-receipt/run-build-receipt/evidence.zip）