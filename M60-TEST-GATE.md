# M60 实机研究准入清单

当前候选 M59d2 / alpha.59.9。核心 61/61 通过；宿主构建、游戏加载及行为均未验证。
使用独立测试实例和新世界，不使用重要存档。Java 21、Gradle 8.12.1、Minecraft 1.21.1、NeoForge 21.1.200 为构建基线。

## G0 构建
Windows PowerShell 在解压后的 skylyn-minecraft 目录运行：
`powershell -ExecutionPolicy Bypass -File .\build-host.ps1`
如果 Gradle 不在 PATH，传入 -Gradle 完整 gradle.bat 路径。
保留 build-host.log。只有 BUILD GATE PASSED 才安装输出的唯一匹配 JAR。
脚本本环境未运行（无 PowerShell/Gradle）。

## G1 加载
移除旧版 SkyLyn JAR，安装新 JAR，启动独立实例。
/skylyn version 必须显示 alpha.59.9。记录 latest.log、debug.log 和 JAR SHA256。

## G2 召唤
开启作弊，在空旷地面执行 /skylyn spawn_survival。
/skylyn auto_status @e[type=skylyn_minecraft:actor,sort=nearest,limit=1]
/skylyn auto_tasks @e[type=skylyn_minecraft:actor,sort=nearest,limit=1]
记录实体 UUID、饥饿、库存、任务状态。授权仅2400游戏刻，普通 summon 不自动授权。
无资源授权时不应修改箱子或作物。若失败，先修复，不进入下一阶段。

## G3 单机制
按 M59B、M59B2、M59B3、M59B4、M59C、M59C2、M59D 的 HOST-TEST 文档逐项测试。
每次仅改变一个变量。记录初始/结束库存、方块、任务、权限和实际效果。
旧文档版本号以本候选 alpha.59.9 为准。

## G4 组合与负面测试
威胁打断生产、授权撤销、箱子替换、区域冲突、存档重载。
禁止未授权修改、重复交付、库存凭空增加。发现即停止实验并保存日志。
M60 不以长期生存成功为预设结论。完整农业、建筑、长期自治、跨 Mod 通解仍是研究目标。
