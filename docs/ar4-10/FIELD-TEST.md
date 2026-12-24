# AR4-10 真实游戏测试
## 手动快速测试（推荐首先执行）
1. 使用 JDK 21，打开本仓库根目录。在 Windows 运行：
```
python tools/build_gate.py --gradle wrapper --require-clean-source --receipt D:/SkyLynTests/AR4-10-build.json
```
如已缓存 Gradle 发行包及全部依赖，可加 `--offline`。如果构建失败，停止安装并提供完整错误日志，不使用其他版本 JAR 冒充本版。
2. 构建成功后，在 `neoforge-1.21.1/build/libs/` 找到本次构建的运行 JAR。仅保留一个 SkyLyn Minecraft mod，使用 Minecraft 1.21.1/匹配 NeoForge 21.1.200 环境。备份世界；优先新世界。
3. 在游戏内检查 `/skylyn version`，应显示 AR4-10 / 0.4.0-alpha.10。使用 `/skylyn spawn_survival 1 full 24` 做单人基础能力检查；另开同条件新世界使用 `/skylyn spawn_survival 16 full 24` 做组织测试。需要4人中间规模时另开世界执行 `/skylyn spawn_survival 4 full 24`。不要将不同版本或不同规模混在同一个已有聚落。
4. 建议每组观察至少一个完整游戏昼夜（24000 tick；20 TPS 约20分钟），可在前5分钟发现明显卡死/异常时提前结束，记录实际时间和原因。不是规定完成所有任务的时限。空手召唤、可观察树木和无裸露石材的地形尤其有用。不要主动提供物资或替它们清障，除非将干预明确记录成单独试验。
5. 保存 debug.log，最好同时记录开始/结束坐标、种子、成员数、委托模式、是否人为干预、观察到的实际行为和截图。崩溃则提供 crash-report 及完整构建/运行日志。普通 debug.log 没有原生状态和效果证据时只作诊断。
## 重点观察
| 检查 | 现场标准 |
|---|---|
| 基本技能 | 完整树干、清障、真实拾取、原生合成，不退化 |
| 组织探索 | 普通调查人员数量、共享发现被其他成员利用、生产交通与重复调查区分 |
| 生产服务 | 备用镐制造、实际存仓和其他成员领取、后续真实工作 |
| 空间建设 | 工作台、箱子、炉子相对位置、操作通道、住宅与照明 |
| 矿道 | 实际泥土开挖、三段推进、保留支撑、真实下行与返回 |
| 重复行动 | 同一矿面反复接近、同一掉落反复尝试、无效空转、频繁摆头 |
| 重启 | 另做有备份的正常关服/重新授权试验，旧工程重新核实，库存和权限不虚增 |
## 正式实验
已有自动化 suite 使用独立一次性世界。先预检，再追加 --execute-disposable-worlds 执行：
```
python tools/playability_suite.py --template "D:/NeoForgeServer" --output "D:/SkyLynTests/AR4-10-N1" --actor-counts 1 --require-clean-source --ticks 24000 --seed 7142026 --repeats 2
```
通过基础测试后换独立输出目录，使用 --actor-counts 4 或 16。实际路径、JDK 路径、Gradle 及内存按本机调整。不要覆盖真实世界。
```
python tools/ar4_acceptance.py D:/SkyLynTests/AR4-10-N1
python tools/ar4_collective_audit.py debug.log
```
保存 evidence.zip 和 build-receipt.json。与 AR3-07def、AR4-06、AR4-09 使用各自版本匹配的工具同条件重放；A/A 先测波动，再比较。两次重复是探索性方案，不是统计充分性证明。EVIDENCE_READY 仍需逐项功能与效率审查。
