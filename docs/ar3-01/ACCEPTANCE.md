# AR3-01 实机验收（本轮均UNTESTED）

先执行完整构建（用本机实际路径）：
`python tools/build_gate.py --gradle wrapper --require-clean-source --receipt D:/SkyLynTests/ar3-01-build.json`

然后沿用AR3-00单Actor自然世界测试，基线和候选各自构建、独立输出；相同模板、seed及参数，先预检，追加执行选项才启动：
```
python tools/playability_suite.py --template "D:/NeoForgeServer" --output "D:/SkyLynTests/AR3-01-N1" --actor-counts 1 --require-clean-source --ticks 24000 --seed 7142026 --repeats 2 --execute-disposable-worlds
```
读取evidence.zip及每次运行playability.json中的perception_evidence。观察真实生产，不仅比较感知数量；保留AR3-00恢复审查。

| 场景 | 真实判据 |
|---|---|
| V01 | 前方可见树干/树冠、岩石、水被发现；背后物体经主动转头或明确补充观察后发现 |
| V02 | 墙后隐藏资源不凭主视觉成为已观察；移除遮挡后才有当前表面证据 |
| V03 | 未加载/越权/世界边界方向缩短或拒绝，不加载未知区块或取得新权限 |
| V04 | 观察不同树冠/树干，正确区分可见patch及未知部分；玩家保护不放松 |
| A01 | 实际服务端敌对声音形成粗方向线索；远处/遮挡/不同维度/取消事件的负例 |
| A02 | 听觉不直接攻击或获取精确隐藏实体；活动动作不被转头控制抢占 |
| E01 | 原资源地图与设施认知不退化；真实木材、工作台及工具效果与基线对照 |
| E02 | 实际主线程感知/决策耗时、tick间隔、内存、采集成果以及4/16规模复测 |

这些是人工/宿主验收规范，未新增独立的V/A场景自动运行器；不声称离线测试已经验证原生遮挡或声音事件。现有最小夹具回归仍需运行。未测、缺测、真实零、行为失败分别记录，不自动通过。
