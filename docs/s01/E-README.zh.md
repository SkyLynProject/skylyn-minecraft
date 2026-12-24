# S01-E · 基地与仓储建设

## 输入及真实对照
基线 S01-D SHA256 `22564012565e9d3ec7ebe162502cef8d4ff7c2a666473651644d6c45d9d898ea`；旧 AR4-14J debug.log `c9f8cdb37a039096c2a2667eca8bc1f112e38f8578250faeaf4381ce84dc557c`；新上传的 local-field-2026-12-25.log SHA256 `55bd410747be367e2afff2d34646c8456b77bfea7623860a57ff6ee484fe6566`。
主仓 pin 61f4eaf045023c7ba4a8f39ee6c8198c401d282d，Skill 0.12.2。遵循主仓与领域 AGENTS，使用 ENG-08/09 等相关知识路线及实际 Host 路径；不改变冻结 v2.0，不提升研究候选为强制规范。
新日志为 AR4-14J alpha.16、Minecraft 1.21.1、NeoForge 21.1.251、Java25、16 FULL、radius24、snapshot=true，FIELD_START tick500；最后工作事件 tick3279，不是24000tick完整验收，更不是S01-D实机。日志中1110公共工作台、1546材料仓库、1716通用仓库成功登记，1673材料公共需求 SATISFIED；82条 TRANSFER_OBSERVED 成功事件（材料44次入库16次取用，通用17次入库5次取用），608条原始效果记录、32条状态记录（包含无成员的启动快照）。没有 SHELTER_PLANNED 或 SHELTER_BLOCK_OBSERVED，不能声称已完成实体遮蔽建筑。不同地形/环境下原14J存在实际可工作的设施链；保留它。此前失败日志同为14J、但材料箱持有者重复 service_pose_or_site 11次；不能将新旧非受控地形观察当作版本效果。

## 已修改的实际执行路径
- `SettlementSession.facilitySites` 对已承诺的所有设施位置采用与 `facilityScore` 一致的交通处理，不再仅对工作台忽略历史交通偏好。实际基地通道、已登记设施、玩家保护、当前授权仍为真实约束。原非工作台计划点可能被历史交通数筛掉，导致同一位置反复生成接近任务、却不产生放置任务。这是代码上的矛盾，不声称已证实为旧日志的唯一根因。
- `plannedFacilityCandidate` 区分已承诺设施的候选几何与立即原生放置条件。持有建筑物品的 Actor 自身暂时站在效果格上，不再因此完全丢失 FACILITY 候选；原 advance 中 FACILITY_SELF_OCCUPIES_EFFECT -> approach 路径负责移动到其他合法交互位置。其他实体占用仍拒绝；实际 `placeable`、`build`、table placement port、RestrictedActorPlacement、真实库存 debit 与 effect receipt 不放宽。
- `planFacilitySlots` 对尚未建成的非工作台位置，在无当前预约、无登记、无未知效果 fence 且实际合法可见为空的条件下，增加可确认的承重变化、头部被遮挡、相邻箱体间距等重新选址原因；不清除环境方块，不因单次视线失败或人物占用而搬迁。已有成功/未决效果及工作台稳定任务仍保留。实际设施任务失败结算时，仅在原有布局/通道确证或可见结构矛盾下释放未建位置并重核 preparation。保留原 site rejection 有限重试记忆。
- `WarehouseLedger` 和实际 native transfer 不变；已有合法入库使命携带实际可交货物而目标库存观察过期时，把原 INSPECT 作为同类别 delivery 的前置动作候选，复用真实仓库身份、可见性、权限、玩家使用及 relay 排他检查。实际检查结果一次性作为该使命条件进展，零产量信用，不能重复刷新预算或冒充交货。避免原 DELIVER 只能等待另一个 INSPECT 使命的隐式依赖。正常可直接存取仍走原路径。
- `WorkshopShelter.coveredBays` 增加10个方块的开放式遮雨工作区候选：2根双高支柱、6格连接屋面，覆盖工作位与服务位，保留入口和外部通道。保留原30方块围合工作棚；只有原完整候选无可用几何时才尝试紧凑候选。仍通过原 planShelter、shelterOffers、shelterBuild 及实际逐格库存扣减与工程观察回执，不创建第二建筑管理者。材料选择同时考虑新鲜已确认的公共可用材料和原个人库存，库存预测不授予支出权。小棚不是防怪房屋；未证明原生施工可达或完成、实际使用与安全性待验收。
- 原战略货物预测口径未重写：新旧14J对照说明有合法仓库建成时原等待预测可以转为实际共享库存。本轮修复设施和交付衔接，而不盲目把个人库存已足却缺仓的情况变成更高采集压力；F仍需检查预测覆盖但实际长期无法交付的组合停滞。
- 版本 S01-E / 0.4.0-alpha.21。

## 验证
372 Java文件编译 PASS；178/178 Core smoke PASS；149/149 Python PASS；43 Host文件语法解析 PASS。FacilitySitePlanSmoke 增加未观察、已登记、未决效果、身份不符拒绝释放与合法空位重新选择；WorkshopShelterSmoke 保留30格原模板回归，验证紧凑10格4方向、实际入口空闲、覆盖工作位、可由承重面逐步连接、每格真实 debit 模型。Core检查不是实机证据。
实际 build gate BLOCKED：本环境没有离线 Gradle 8.10.2 wrapper 发行版；完整 NeoForge 类型检查/JAR/原生执行 UNTESTED。未连接用户的本地服务器。新日志只验证旧14J的部分原生成功路径，非新版验证。F仍须核对完整构建、固定16 FULL/24000ticks、实际木石、探索利用、实体基地和仓储跨成员协作、稳定性、真实成本及历史有效能力。不要把注册设施、模型几何、动作选择或入库预测当作完成建筑或实机通过。
