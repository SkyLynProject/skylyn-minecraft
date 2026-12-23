# AR3-00 退化审查

## 1. 双基线与证据边界
现有完整Git历史可定位M60b/c、M76a/e与AR2-09f的源码及tree身份。
M60b/c的SettlementSession较小，仍然具有候选选择和短租约，不能仅凭较少代码认定它已经解决持续技能或组织问题。M60b旧日志确认加载/召唤但无SKYLYN_WORK效果记录，M76a缺少匹配JAR与完整运行证据。均待重新构建和实机复验，不是成功认证基线。09f有失败历史日志，缺少独立快照及JAR链。
Git历史与最新候选各自保留；不直接回退到旧版，也不破坏现有权限、任务身份、资源预约、未决效果围栏。

## 2. 真实09f报告
运行报告255–3646 tick、16个不同Actor身份，493次DECISION，其中423次SCOUT，14采集、17拾取、38生产、1设施。
首次FACILITY_SHARED(table)在1666 tick。建成后报告149次SCOUT、36次生产、2次采集、5次拾取。652次RECIPE_DECISION_GRACE，266次SCOPE_MISMATCH及142次NO_LOCAL_OFFER的IDLE_REASON，180次MISSION_PAUSED。以上是报告数，不是持续时间或独立因果失败数。原日志没有SKYLYN_EFFECT与SKYLYN_STATE记录，也没有TREE_STEM_RESULT。后者不等价于零完整树木，更不等价于绝对未采集。保留统计，不复制私有原日志。
修订假说：在现有可用配方、工作位置、任务前置条件与准入交界存在缺口；频繁请求/报告不能直接解释根因。必须做隔离技能实验与实际自然世界对照。

## 3. 代码边界审查
- `SettlementSession.observe`: 48项批次，移动导致scanOrigin重置，局部偏移检查与视线过滤结合；naturalLog另外进行有限叶片邻域检查。尚未建立对象级主动视觉与真正听觉事件。AR3-01应替换感知输入组织方式而非无边界扩大扫描。
- `observedStem`: 完全可见树干判断对遮挡保守返回0。`MiningSession`, `MoveSession`, `PickupSession`, `TemporarySupportSession`已有实际技能机制；目前主流程不足以处理完整树木的多步骤清障、重新观察及回收。AR3-02优先增强原技能，逐项验证合法放置、采集、障碍与回收，不降低玩家土地保护。
- `planGroup`: 读取成员实际库存，但`OrganizationKnowledge`发布transferable子集。OA应独立记录全部受控Actor实际物品、组件、装备、代次和时间；历史快照不自动成为资源权限。不能跨重启自动恢复所有权/执行租约。AR3-04采用现有L2 owner而非另一套资源账本。
- `choose`、`commitBest`、`processLive`与`finish`: 多种候选、scope、使命及局部计划在执行边界耦合。底层Move/Mining代码在AR2间没有与SettlementSession同等增长。不是自动证明门禁过多或应删除安全约束；用实际最小工作链找到丢失的准入或前置条件，再局部修复。
- 工作台后停滞：先区分实际取得工作台、合法设施登记、进入可交互位置、配方可用与实际产物。设施建成不等于已被有效利用。

## 4. 跨项目依据
读取VERA20K AP022候选文档、AP120合并资料索引、最新CAP×FERRY恢复报告及SC2 RC85验证记录。AP022明确保留旧紧急决策路径和唯一执行owner；历史AP022是否真正优于AP120仍需同宿主历史复现。CAP×FERRY报告强调实际宿主tree对齐，采集完整性不等同强度通过，并报告其候选原生构建/新实战未测。RC85报告记录实机、源码指纹、局部变化以及不产生行为效果的改动；不能将这些报告推断为所有SC2版本无退化。未运行任何外部项目，不复制其源代码或日志。
实际运行用户仓库开发skill的EXEC-01、ORG-02、ENG-11、ENG-13、ENG-14、ENG-03查询，见skill-lookups.json。按双基线、真实效果、缺测独立和条件化迁移处理；没有修改SkyLyn规范。
