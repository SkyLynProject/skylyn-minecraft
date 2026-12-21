# AR2-01e — 首场景验收与证据

## 可控测试
`core/src/test/java/skylyn/minecraft/core/PlacementInteractionSmoke.java` 使用同一核心 gate、确定性 Mock。覆盖实际可观察增量、重复提交、撤权、重新授权身份变化、状态过期、外部目标改变、保护拒绝、版本/规则不匹配、缺失观察、权限在准入中改变、原生拒绝无变化、原生提交前撤权、已接受后撤权对账、原生异常、原生拒绝但世界改变、提交成功但无实际效果、缺失效果、未知地点阻断、重入拒绝、容量上限及不支持方块。Mock 通过不证明原生代码或事件回滚正确。
`tools/placement_evidence.py` 审核运行日志中的 HOST_PLACE_PROPOSED / HOST_PLACE_RECEIPT / HOST_PLACE_REGISTERED，并检查操作身份、前后计数、实际块声明、状态及归因、登记必须有已确认收据；缺少日志区分 NOT_OBSERVED、未完成收据、已确认未登记。它检查日志自洽性，不是独立 Host 快照或 C2 认证。`tools/test_ar2_01.py` 四个合成测试通过。
使用 `python tools/placement_evidence.py <debug.log>`。真实效果还须独立核对目标方块、物品栏、权限、设施登记、真实时序与是否出现其他副作用；不能用日志本身证明日志所述事实。

## 真实 CX0
延续 AR2-00e 12 项场景；本轮未生成固定初始条件的自动化 Host fixture，留 AR2-02 与持续 Task 接入同时建设。主自治路径已改，而旧 `/skylyn place_table` 手动路径未改，不能用旧入口测试代替新端口。当前 C2 全部 UNTESTED；构建 BLOCKED。不要要求反复运行 16 Actor 测试作为本轮证明。
下一步：
1. 在用户已验证过的准确 .200 构建环境执行 `python tools/build_gate.py --gradle wrapper --offline`（本地 Wrapper 发行及缓存可用时），确认运行 JAR SHA256 和 `/skylyn version` 的 `AR2-01 / 0.2.0-alpha.1`。若使用 .252 实机另记录版本，不自动当作精确 .200。
2. 用受控的一次性世界/任务初始化，单成员持有真实1工作台、目标合法、普通到达即可。复用主路径，禁止旧控制器同时发动作。观察正常放置和准入事件取消；事件取消后目标和完整库存恢复/不变。
3. 在可控事件监听/故障注入中分别验证撤权、重新授权、外部修改、库存变化、监听器抛异常、原生拒绝或不确定，独立确认未知时没有盲目重放。注意 Host 的显式事件测试需要专门测试配置，不通过修改生产世界进行。
4. 稳定的 Task、固定位置/委托位置、组织登记、持有成品不再找材料属于 AR2-02。只有真实 CX0 可靠成立，再增加空手、木板、4/16成员条件。保留失败证据。
5. 记录端口调用次数与时间、Server tick p95/p99、实际耗材/方块/完成时间、拒绝及未知，不用单纯 CPU 或活动任务比率衡量。当前没有真实性能数据。

## 验收状态
C0：切片路径/所有权证据已新增。C1：本切片纯核心可控测试 PASS（有限范围，不是整个 INT/AUTH/EFFECT 不变量认证）。C2：UNTESTED，宿主编译 BLOCKED。E1/E2：UNTESTED。
