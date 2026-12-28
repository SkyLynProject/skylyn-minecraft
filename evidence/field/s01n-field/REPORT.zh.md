# SkyLyn-Minecraft S01-N 实机研究报告（中文）

**运行标识**：S01-N / 0.4.0-alpha.30（原生 Tick Sprint 模式）
**对照基线**：S01-M / 0.4.0-alpha.29（同 seed 19970823、world_spawn、sprint 同模式、研究登记册 S01-N-M-matched-v1 配对）
**运行配置**：固定 seed 19970823、世界默认出生点（origin_mode=world_spawn，实际 origin 0,64,288，与 M 同）、16 FULL Actor、radius 24、24000 measured ticks（实测 server tick 200→24200，241 个完整采样，missing/extra ticks 均空）、空初始库存、正常生存、snapshot=true、独立 NeoForge 21.1.251 服务器、Java Dragonwell 21、0 ERROR/Exception。
**sprint 证据**：`tick sprint 24200t` 控制台直写，sprint 完成 331 TPS（3.02ms/tick），无需 OP。
**版本差额（如实报告）**：N 项目声明 NeoForge 21.1.200 / Gradle wrapper 8.10.2；实际运行模板 NeoForge 21.1.251（同 M/L）。构建 JAR SHA256 30294131；suite 运行 manifest JAR SHA256 57f47e77（run-build-receipt 同场绑定）。
**证据归档**：`s01n-field/`（server.log 45MB、state.jsonl、measurement.log、field-review.json、acceptance-review.json、build-receipt、run-build-receipt、run-study-plan、evidence.zip）

---

## 一页结论

**是否有真实进步**：是，S01-N 相对 S01-M 在稳定性、农业、伐木、石材上全面进化（N1/N2/N3 机制证据出现）。

- **稳定性（显著进化）**：effective 73.2%（M 54.6%、L 42.3%）、idle 25.7%（M 44.8%）。SCOPE_MISMATCH 大幅下降（11.4M→5.4M）。**进化但仍未达 ≥85%**。
- **农业 N1（真实进展）**：dry_sow_receipts 9（真实 dry sow 回执）、till_receipts 10、plant_receipts 10、observed_farmland_sites 10、observed_wheat_on_farmland_sites 10（土壤变 farmland、上方变 wheat）。FARM_SITE_READY 5、FARM_SITE_HINT 54、FARM_BED_SEARCH 38。**进化（真实耕种/种植，但未成熟收获）**。
- 伐木：任务边界原木下界 133（开采 153，M 98/122），craft gains oak_planks 160、stick 96、wooden_pickaxe 15。**进化**。
- 石材：任务边界石材下界 31（开采 57，M 21/37），cobblestone 确认入库 31，stone_pickaxe 1。**进化**。
- 仓储/共享：matched TRANSFER 141（EFFECT）/334（WORK），confirmed_shared general 81 + minerals 12。**保持**。
- 探索：RESOURCE_SOURCE_ADOPTED oak_log 93、birch_log 9、cobblestone 42。**进化**。
- N3 局部试错：L3_LOCAL_TRIAL 962（情境失败记忆/重排序）。
- 运行时：0 错误、241 PERF 采样、mod 开销 ~2.7ms、sprint 331 TPS、0 死亡。

**是否退化**：无能力退化。末态 16/16 存活（0 死亡，全 2.0HP/饥饿0）。

**最主要堵点**：
1. 稳定性 effective 73.2% 仍未达 ≥85%（NO_LOCAL_OFFER 6.6M + SCOPE_MISMATCH 5.4M 主导）。
2. 农业未成熟收获：mature_observations 0、CROP_MATURE 0——24000 ticks 内作物未成熟（真实耕种/种植已发生，但无收获/食物）。

---

## 五项能力逐项（对照 S01-M，非受控；同 sprint 配对）

### 1. 生存机制 —— 保持
- 0 死亡 / 0 复活。末态全 2.0HP/饥饿0。复活链未触发（UNTESTED）。

### 2. 农业 N1/N2 —— 进化（真实耕种/种植，未成熟收获）
- dry_sow_receipts 9、till_receipts 10、plant_receipts 10。
- observed_farmland_sites 10、observed_wheat_on_farmland_sites 10（真实土壤→farmland、上方→wheat）。
- FARM_SITE_READY 5、FARM_SITE_HINT 54、FARM_BED_SEARCH 38、bed_receipts 0（FARM_BED_INPUT 0）。
- soil_rejections：SOIL 1689、COVER 1685、DRY_SOW_SIGHT 285（拒绝原因记录）。
- mature_observations 0、CROP_MATURE 0——**未成熟收获**（24000 ticks 内作物未成熟，无食物产出）。
- N1 假设部分证实：真实 dry sow + 土壤变 farmland + 上方变 wheat；但反证（未成熟/无收获）保留。

### 3. 伐木 —— 进化
- 原木下界 133（开采 153），craft gains planks 208、stick 96、pickaxe 15。

### 4. 挖矿/石材 —— 进化
- 石材下界 31（开采 57，cobblestone 确认入库 31），stone_pickaxe 1，coal 采用。

### 5. 探索 —— 进化
- RESOURCE_SOURCE_ADOPTED oak_log 93、birch_log 9、cobblestone 42。

### 6. 基地与仓储 —— 保持
- confirmed_shared general 81 + minerals 12。matched TRANSFER 141。跨 Actor 存取。

### 稳定性 —— 进化但未达标
- effective 73.2%（M 54.6%）、idle 25.7%。SCOPE_MISMATCH 11.4M→5.4M。
- 未达 ≥85%（NO_LOCAL_OFFER 6.6M + SCOPE_MISMATCH 5.4M）。

---

## 追根（L1-L4）与下一轮修复

### 问题 1：稳定性 effective 73.2% 未达 85%
- SCOPE_MISMATCH 5.4M、NO_LOCAL_OFFER 6.6M 主导——L2 任务筛选与 L3 替代工作衔接摩擦。
- 修复：本地候选空/范围外时按 workload/距离推荐替代任务。

### 问题 2：农业未成熟收获
- 真实耕种/种植已发生（dry sow 9、till/plant 10），但 mature 0——24000 ticks 内作物未成熟。
- 待验证：作物生长时间 vs 窗口长度；是否需更长窗口或加速生长（非改随机刻）。

---

## 证据与局限
- 原始日志只读归档 `s01n-field/suite/runs/n16-r1/.../server.log`（45MB，tick 200→24200）。
- S01-M 为配对历史对照（同 sprint、同 seed），单场迭代不可推断显著性。
- sprint 模式与 realtime 版本成绩不直接比较。
- 农业未成熟收获、复活链、真实食物恢复为未实际发生/UNTESTED 项。

## 产物
- `s01n-field/REPORT.zh.md`、`FINDINGS.json`、`MANIFEST.json`、`SHA256SUMS.txt`
- `s01n-field/suite/`（server.log/state/effects/measurement/acceptance-review/field-review/build-receipt/run-build-receipt/run-study-plan/evidence.zip）