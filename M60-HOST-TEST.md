# M60 实机测试（专用测试世界）
**候选源码，不是已经编译或经过实机认证的 JAR。** 不要用于重要存档。
Minecraft 1.21.1 / NeoForge 21.1.200 构建基线 / JDK 21 / Gradle 8.12.1。若本地使用其他 21.1.x，记录实际版本。

## 1. 本地编译
Windows:
```powershell
powershell -ExecutionPolicy Bypass -File .\build-host.ps1
```
Gradle 不在 PATH 则传 -Gradle 绝对路径。确认 BUILD GATE PASSED 和 JAR SHA256，移除旧版 JAR，只安装匹配 0.1.0-alpha.60.0 的新 JAR。

## 2. 最少输入的客户端实验
开一个全新可作弊的生存世界，找有树和可见自然资源的空地（最好有裸露石头、煤矿和野生甜浆果）。不要在玩家建筑旁召唤。执行一次：
```
/skylyn spawn_survival
```
即以命令位置为中心授予横向 ±24 / 垂直 ±12 块的工作区域，授权七个游戏日，仅本服务器会话有效。无需 auto_enable，无需一条条指挥采集、战斗、合成。重复召唤可测试多实体。
普通原版 summon 不隐式取得世界改造权限。若重启、超出工作区域、卸载、撤销或效果不确定，自治停止；需要重新明确授权。
查看日志 SKYLYN_WORK；调试可选 `/skylyn auto_status @e[type=skylyn_minecraft:actor,sort=nearest,limit=1]`。撤权可用 `/skylyn auto_revoke @e[type=skylyn_minecraft:actor,sort=nearest,limit=1]`。
道路由反复走过的合法泥地/草地铺圆石，消耗携带材料；火把依需求照明；三类仓储需要自己先生产箱子、随后自主搬运，不是出生即赠品。不要为了演示用命令替 Actor 执行工作。
默认不改变世界昼夜。若采集或施工失败检查 mobGriefing、地形、物品来源、授权和任务失败原因。

## 3. 独立 dedicated server（一键运行实验）
先准备已经用官方 NeoForge installer 安装、由你接受 EULA 的**独立测试服务器目录**，配置独立世界，mods/ 放入新构建的唯一 M60 JAR。关闭任何正在占用该目录的服务器，确保 Java 21 可执行。
在本项目目录使用 Python 3.9+：
```powershell
python tools/server_research.py --server-dir "D:\\SkyLyn-test-server" --disposable-test-world --actors 1 --x 0 --z 0 --ticks 24000
```
Linux 示例：`python3 tools/server_research.py --server-dir ./test-server --disposable-test-world --actors 1 --ticks 24000`。
位置由 heightmap 选择表面；复杂地形/水域的出生可能失败，选其他 x/z 并记录。脚本设置 fixture 区块加载，等待后召唤，记录 build/JAR、配置、游戏刻、行为日志和退出结果。不会给 Actor 发 move/mine/craft/attack 等行为命令。不自动接受 EULA。必要时显式 --args-file。
输出 runs/<timestamp>/manifest.json, server.log, summary.json。服务器日志不是独立的游戏回放；实际核对区域、库存、箱子、方块和健康。脚本退出代码 0 仅代表完成时间窗口/Actor 数量/正常退出条件，与功能门通过不同。

## 4. 验收门（必须实际观察，不是代码存在即通过）
- G0: Java/Gradle 构建成功，加载 alpha.60.0，无原生 API 错误。
- G1: 空包 Actor 出生后有 REGISTER / DECISION / OBSERVE，实际位置改变、探索发现；受阻能返回原因。
- G2: 真实自然资源被移除，真实掉落被拾取，库存变化；测试断开资源和换配方；制作工具或设施实际消耗输入。
- G3: 可见单个敌对生物，确认伤害或有效规避，不能将目标消失记作击杀；空腹消耗及进食真实变化。
- G4: 在能取得圆石和煤的地图，观察道路只置换授权的草/泥，火把实际消耗与亮度，箱子实际建成/存入/取出，别的箱子不能使用。
- G5: 2 Actor 竞争同资源，唯一任务及位置预约；无越权、无凭空物资、无重复结算。撤销时正在运行的动作须停止，阻止后续提交。
- G6: 24000 tick 无行为命令。记录生存、营养源、失败及恢复，不预设成功。若无食物或无人可用资源，失败是合法负样本而非通过。
- 遇到 HOST 编译错误或静止先保留 build-host.log、latest.log、server.log 和 summary（如有），不要用调试指令掩盖。
