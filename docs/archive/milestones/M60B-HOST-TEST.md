# M60b 实机验收（从 M60 升级）
Minecraft 1.21.1 / NeoForge 21.1.200 / JDK 21 / Gradle 8.12.1，版本 0.1.0-alpha.60.1。

## 构建、安装
```powershell
powershell -ExecutionPolicy Bypass -File .\build-host.ps1
```
确认 BUILD GATE PASSED、匹配版本以及输出 JAR SHA256。先备份存档，建议新测试世界。移除旧版，不同时装两个 SkyLyn JAR；客户端和服务器安装同一新 JAR。旧会话的授权不会因读取 NBT 恢复。

## 一次游戏内命令
找一片平坦自然空地，周围有树林，远离玩家建筑。运行：
```
/skylyn spawn_survival 4
```
不附数量默认 1；1–16，受整个会话 16 个可用自治名额、安全位置限制。如返回 3/4，只有三个成功注册。实体有短 UUID 名称及四种皮肤；不要再用调试命令指挥他们。

## 观察项
1. 单实体先行复核：平地直线是否连续移动而非每格停止，拐弯、跳跃、发现未知地形或被阻塞是否正常。
2. 砍树：看向实际目标、原生挥臂与真实裂纹同步；空手可见，持有适配工具时应显示该工具，真实库存耐久与掉落一致。取消或采集失败时裂纹清除。
3. 实际合成、放置、拾取、进食、存取物品：使用实际物品的短时展示，不等同于凭空生物或装备新增。战斗观察挥臂、主副手、真实目标受伤。
4. 四个 Actor：抢同一资源或路径时应区分各自任务；尽量在有空地和多个目标的场景验证。不要让多个实体挤在单格洞口作为唯一测试场景。仍可能等待、重规划、无路径。
5. 若异常静止、重复顿挫、穿模、手持物未显示、裂纹滞留，记录 latest.log、实际命令与简短视频；保留 SKYLYN_MOVE 及 SKYLYN_WORK 日志。移动日志中的 continuous、retries、peer_waits 是后续针对 L3/L4 的诊断依据。

## 无客户端长跑
```powershell
python tools/server_research.py --server-dir "D:\SkyLyn-test-server" --disposable-test-world --actors 4 --x 0 --z 0 --ticks 24000
```
使用已经安装并接受 EULA 的独立测试服务器；脚本只负责起服、加载测试区、一次批量召唤及采集日志。独立服务端可验证任务、库存及移动遥测，不能验证客户端模型。参照 M60-HOST-TEST.md 的长期验收门; M60b 未宣称它们全部通过。
