# AR4-14J 本地合并、编译与16 Actor实机观测

## 1. 合并方式
累计补丁基于本对话最初的 `skylyn-minecraft-m62.zip`（实际 AR4-14C 源码），覆盖 14D–J。
先备份本地仓库或建立 Git 检查点。解压累计补丁到独立目录，不直接覆盖仓库。
从补丁目录运行：
```
python apply_patch.py "/path/to/skylyn-minecraft"
python apply_patch.py "/path/to/skylyn-minecraft" --apply
```
第一条仅检查，第二条才实际写入。接受已知 14C–I 文件版本和已应用的 14J 文件；本地未知修改冲突则不写入任何文件。可手动三方合并。补丁中的 `payload/` 为目标文件，manifest.json 有新增、修改及删除清单。必须删除旧 `core/src/main/java/skylyn/minecraft/core/ProjectActionPermit.java`（不要保留旧单次 permit 类）。
独立完整源码 ZIP 可用于全新目录编译，不建议直接覆盖含有未提交修改的本地目录。

## 2. 编译门
JDK21，NeoForge 1.21.1 / 21.1.200，Gradle wrapper 8.10.2，Python 3.10+。
在 Minecraft 仓库根目录：
```
python tools/build_gate.py --gradle wrapper --receipt build-receipt.json
```
有完整缓存才加 `--offline`。如果直接 Gradle 编译，仍需检查版本、真实 JAR 内容及构建记录；不能用旧 JAR 代替。
预期 `host_build=PASS`, `jar=PASS`, `rebuilt=true`，构建前后输入指纹相同。JAR 在 `neoforge-1.21.1/build/libs/`。若失败，先返回完整错误输出、build-receipt.json、Java版本，不继续实机。
本环境仅 Core 及源码语法验证通过，完整 Host build 未通过；你本地是首次完整类型编译门。

## 3. 手动观测（推荐第一次实机）
- 安装唯一新版本 JAR，移除旧 SkyLyn JAR；其他环境保持不变。
- Minecraft 启动器 JVM 参数增加 `-Dskylyn.research.snapshot=true`（专用服务端可加到 user_jvm_args.txt）。启动后用 `/skylyn version` 核对 `AR4-14J / 0.4.0-alpha.16`。
- 独立全新生存世界，normal 难度、正常规则（mobGriefing=true）；选择有树木、可达地面、自然资源的合法测试区域，记录 seed、坐标、地形、配置及 Java/NeoForge 版本。避免已有设施和投放物资。
- 仅执行一次 `/skylyn spawn_survival 16 full 24`，确认实际生成16/16；不要补刷到不同组。若不足16，记录失败并更换全新合适场景重试。
- 保持区块加载、不暂停游戏，不手动替 Actor 生产、放置、运输或清障；旁观可用 spectator，注意单机菜单暂停或离开区块造成的影响。记录人工干预。
- 观察约2802 ticks 初期行为及24000 measured ticks 长窗口（20 TPS 下约20分钟，实际看 server tick）；100 tick 的采样边界意味着为获得完整24000间隔，宜略多观察一个采样周期。出现严重异常及时停止，保留原始日志。
- 完成后正常退出，保存完整 logs/latest.log（从启动、生成、运行到退出；若轮转保存对应全部日志）。不要仅截取错误。JAR SHA256、build-receipt.json、测试观察笔记、必要截图一起保存。
```
python tools/ar4_14j_observe.py "/path/to/latest.log" --output ar4-14j-observation.json
```
此脚本只读日志，识别新版本出生标志、16人同组状态/性能采样窗口及实际效果记录、一致性审计。`OBSERVATION_READY` 仅说明手动证据可供复核，不是自治或非退化通过；`REVIEW_REQUIRED` 仍应返回原始日志。

## 4. 可选自动化综合测试（不需要1/4/8）
已有独立 NeoForge dedicated server 模板并接受 EULA 时：
```
python tools/playability_suite.py --template "/path/to/template" --output "/path/to/new-suite" --actor-counts 16 --ticks 24000 --repeats 1
```
此命令仅预检。确认模板及输出目录后加 `--execute-disposable-worlds` 才真实构建并运行。需重复时仍固定16（建议同环境3次）。命令不是手动测试前的额外必做项。
结束后可运行 `python tools/ar4_acceptance.py "/path/to/new-suite"`，返回 evidence.zip。见 14I 的 FIELD-GATE-16.md（其中版本说明为历史14I，当前以本文件14J版本为准）。

## 5. 实机记录重点
重点观察树木连续性、叶片障碍、工具选择及使用、掉落实体回收（含水边合法机会）、垫脚放置/拆除、木板/工作台制作放置实际使用、共享仓库/跨成员物资交付、石材及石质工具、熔炉/照明、工程之间依赖、并行生产、任务结束后的进一步发展与故障隔离。
记录时间/坐标/Actor身份、现象、是否复现、预期与实际。未观察到某能力不等于该能力不存在；环境不支持的机会单列。不要以忙碌率代替实际成果。
安全优先：发现越权、库存异常、重复效果、未知原生写入、大量异常或卡死，停止测试并保留完整日志，不人为修饰结果。
