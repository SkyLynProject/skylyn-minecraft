# S01 本地专用服务端追溯入口

用户已有 NeoForge 服务端。综合实机仍只在 S01-F 进行，固定16 FULL、24000 measured ticks。不要在有价值的存档、正在运行的服务端或玩家活动服上执行 disposable-world 工具；以专门复制的测试目录和新世界验证。由本地 agent 在用户授权范围内读取实际源码、构建回执、原始日志并调查，不要求用户先读代码。

编译：在领域仓库根目录执行 `python tools/build_gate.py --gradle wrapper --receipt build-receipt.json`（仅完整缓存可用时使用 `--offline`）。核对 NeoForge 1.21.1 / 21.1.200、JDK21、真实 JAR、版本、构建输入指纹；保留完整编译错误，不使用旧 JAR。

现有 `tools/playability_suite.py` 可先预检：
```
python tools/playability_suite.py --template "独立NeoForge模板目录" --output "新输出目录" --actor-counts 16 --ticks 24000 --repeats 1
```
仅在用户授权该次执行、已确认独立模板及端口且 EULA 已接受时，才加 `--execute-disposable-worlds` 运行（S01-F）。测试工具自动启用 `-Dskylyn.research.snapshot=true`；手动专服则在 user_jvm_args.txt 配置该参数。保存启动至退出原始日志、状态/效果、JAR SHA256、构建回执、seed、坐标、配置和 suite 输出。S01-A/B 的自动工具仍不能代替S01-F验收阈值的完整复核。

林业/拾取追溯（以 actor、task、mission、tick 关联；并非所有事件都含全部字段）：
- `DECISION kind=ACQUIRE/PICKUP`、`TREE_STEM_TARGET`、`RESOURCE_PROCESS_CONTINUE`、`FOREST_STEM_RESULT`：实际工作范围和连续性。
- `BLOCK_OBSERVED` / `SKYLYN_RESOURCE_STEP`、`FORESTRY_REMOVAL_SETTLED`：真实移除与其作用对象，不等同库存。
- `RESOURCE_RECOVERY_BEGIN/RESULT/DEFERRED`、`FORESTRY_PICKUP_SETTLED`、`SKYLYN_PICKUP_APPROACH`：回收实际数量、未解决身份、是否采用中间站位；按 task 与 actor 匹配而非用全局行数当数量。
- `SKYLYN_MOVE` 及 `L4_PROCESS_RESULT`：原生路径结果、等待/驱动 tick、移动距离；路径成功不是拾取成功。
- `SUPPORT_PLAN/ASCENDED/RETURNED`、`FORESTRY_PROJECT_RESULT`：高处作业、临时支持清理、未知义务。
- `MISSION_PROGRESS`、`TASK_BLOCKED`、`EFFECT_OBSERVED`、`WORK_TIME`、`SKYLYN_STATE/EFFECT`：组织采用与实际效果分开判断，未知/未触发不记零或通过。

重点反例：平地正常原木回收不退化；有坡度且直接站位不可见时尝试可见中间点，实际取得木材；部分拾取后继续同树，余留对象不因局部切片清除；受保护/受限制/撤权对象不得写入；高处作业回到地面并清理支持；16人同时生产，不能因接近调查增加集体停滞。不要为了达标强制挖掘、发放资源或替 Actor 完成工作。

## S01-C 矿业补充
- `L2_MINE_PLANNED` 与 `MINE_CONDITION_BLOCKED`（新增 route_missing/route_blocked），核对实际入口、工程下一单元、支持面、照明、回程及是否需要开新工程；不要将地形意图当成已经观测的矿源。
- `L2_WORKLOAD` 中 basic 与 iron 指原生石材/铁矿开采能力覆盖，不是木镐与铁镐数量；`MISSION_ASSIGNED goal=EQUIP:pick` 也可能是石镐升级。
- `SKYLYN_MINE_RESULT`（研究快照开启）：以 actor/process/site 与 `L4_PROCESS_RESULT`、`BLOCK_OBSERVED`、`RESOURCE_RECOVERY_RESULT`、`SKYLYN_EFFECT` 关联，分别验证实际工具、耐久变化、原生方块移除及真正库存取得；drop_observed 不是已回收证明。
- 局部反例：安全非字面空气入口与真实碰撞/液体危险入口区分；已有可采露天矿优先于新矿井；遇合法矿石时在实际工具支持和原任务内开采；停滞工程未动工单元释放但保护实际回程；木镐升级后备用普通木镐入共享库存而非失去最后可用工具。真实木材、石材、建筑产出及16人有效工作需统一复核。

## S01-D 探索补充
- 用 `SURVEY_RESULT` 的 focus/relevant/new_facts/distinct_new_sectors/arrival_samples/headings/independent 分开实际观察、相关信息与其他信息；`SHARED_SURVEY_PUBLISHED` 不等于可用资源；`SURVEY_GAIN` 仅认知工作结果。
- `SURVEY_RESOURCE_DISCOVERY` 的 topic/site/sector 与后续 `RESOURCE_SOURCE_ADOPTED` site/item/observer/observed_tick 对照；再按实际 task/actor/process 与 `SKYLYN_MINE_RESULT`、`FORESTRY_REMOVAL_SETTLED`、`RESOURCE_RECOVERY_RESULT`、真实库存效果核对。相同世界坐标/类型不能因重复观察算两个新区域。采集收益只能由实际原生效果确定。seed等不同机制按实际效果处理；不是所有观察都必须用于生产。
- 重点反例：资源缓存已满时远处新观察仍可发布并被本地/同组成员使用；合法视角与原任务可行工作不退化；当前焦点找矿却发现木材不算找到矿；无信息采样允许有限其他观察角度或区域，不大量重复走同一位置。资源路径失败不全组封锁资源，实际物理及保护限制仍有效。两处实际被利用的新资源区域须由独立原始证据核验，未观测不记为零或通过。

## S01-E 建设与仓储
- 维护者补充的 local-field-2026-12-25.log 是旧 AR4-14J alpha.16、16 FULL/snapshot=true，另一个地形上确认工作台、材料及通用仓库与实际存取，但并未达到综合时长。作为已有能力保留对照，而非 S01 实机证据。
- `L2_FACILITY_SITE` / `FACILITY_PREPARATION_BOUND` / `FACILITY_POSE_DEPART` / `FACILITY_SHARED` 与 `SKYLYN_EFFECT` 关联；持有物品时区分无候选、本人占用效果格、其他实体占用、承重/头部/间距变化、真实通道冲突。`L2_FACILITY_SITE_RELEASED` 不代表物理拆除或效果；遇未知原生回执保持 fence。
- `DELIVERY_CAPACITY_RECHECK` 是该使命内实际库存观察条件进展，credit=0；需后续 TRANSFER_OBSERVED 及实际库存双向变化才是交付。检查物流是否在局部库存过期时自行复查，而非一直等待另一个使命；不把预测入库当共享余额。
- `SHELTER_PLANNED compact=true` 为10格开放式工作棚候选；`SHELTER_BLOCK_OBSERVED` 对照实际方块及每格物品 debit。`SHELTER_CONSTRUCTION_OBSERVED` 仅工程逐格确认，仍需实际可通行、屋面/支柱完好、真实工作使用证据。不得将小棚当防御性住房，仓库也不能只凭空箱登记验收。
- F 固定16人新世界、实际 build/JAR receipt、完整原始状态/效果。保护旧14J已证明有效的台/箱/原生存取路径，同时复核实际基地施工、两个资源类别和跨成员使用。

## S01-F 正式交接
参见 F-AGENT-PROMPT.zh.md（本地 Agent 的完整执行提示词）、F-README.zh.md、F-VALIDATION.txt、F-BUILD-RECEIPT.json、F-HISTORICAL-TRIAGE.json。使用 `tools/s01_field_review.py` 进行同生成后elapsed前缀的只读对照；正式验收仍按实际测量窗、真实效果与独立定性，旧缺测不作零值。保留完整成功与失败日志，不将指标写入运行约束。
