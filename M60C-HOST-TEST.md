# M60c 实机对照测试

Minecraft 1.21.1，构建基线 NeoForge 21.1.200、JDK 21、Gradle 8.12.1。用户 M60b 实机为 NeoForge 21.1.252，以实际构建和运行版本为准。新版本 0.1.0-alpha.60.2。保留本地 Gradle wrapper 等已有兼容配置；备份存档，建议测试世界。

## 构建
```powershell
powershell -ExecutionPolicy Bypass -File .\build-host.ps1
```
确认 BUILD GATE PASSED 和新 JAR SHA256；删除旧 JAR，客户端和服务器安装同一版本。旧会话权限不会随 NBT 恢复。

## 4 vs 16
使用同一世界种子、相同起点、独立的测试存档、相同渲染距离与游戏设置。
第一组 `/skylyn spawn_survival 4` ，第二组另开世界 `/skylyn spawn_survival 16`。一次批量召唤定义一组。无需用行为指令逐项控制。
- 单个 Actor 跑几格平地与正常草地，确认连续移动、实际两个速度/停顿是否改善。
- 观察砍树、拾取、合成、放置、战斗、进食和存取物资。可见动作与实际世界变化对照。若服务器 action=MINE 但客户端没有 SKYLYN_VISUAL action=MINE，记录客户端 debug.log。
- 4 Actor 应在可达且合法前提下共享已建工作台，不应各自建立一套；检查 FACILITY_SHARED 的 role=table 与不同 Actor 使用同一站点的决策。取放物资核对箱子和库存，不以动作代替物资核对。
- 16 Actor 看路径占用、任务等待、服务端游戏刻推进以及客户 FPS。没有可达合法目标时允许真实停顿，但应有 BLOCKED/阶段/移动失败信息。复杂洞穴、悬崖、狭窄通道是独立边界场景。
- 取相同稳定窗口（建议每组至少 6000 game tick），保存 latest.log 和 debug.log。重点 SKYLYN_PERF、SKYLYN_WORK、SKYLYN_MOVE、SKYLYN_CATALOG、SKYLYN_VISUAL。mod_avg_ms 只代表该 mod 的 tick hook CPU 时间，interval_ms 含整个游戏、帧间延时及暂停；FPS 需用户客户端读数。不要将单人暂停菜单前后混在性能窗口中。

## 独立服务端（更容易区分渲染开销）
准备两个已安装并接受 EULA 的独立测试服务器目录/世界。
```powershell
python tools/server_research.py --server-dir "D:\SkyLyn-4" --disposable-test-world --actors 4 --ticks 6000
python tools/server_research.py --server-dir "D:\SkyLyn-16" --disposable-test-world --actors 16 --ticks 6000
```
同种子、相同 x/z、同一 Mod 及配置。脚本仅设置实验区、批量召唤和采集日志，输出 manifest.json / server.log / summary.json。独立服务器不能验证客户端动画。保留负样本。
