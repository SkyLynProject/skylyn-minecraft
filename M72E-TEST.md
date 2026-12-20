# M72e / 0.1.0-alpha.72.4 综合实机测试说明

这是 M72a–d 的整合候选，不是已通过实机验收的版本。
请使用独立的新测试世界，保留原版本和世界备份。

## 构建
在源码根目录运行：
```powershell
python tools/build_gate.py --gradle wrapper
```
原 Wrapper 的 distributionUrl 仍指向原开发电脑的本地 Gradle 8.10.2 分发包。如果本地路径不存在，使用实际安装的 Gradle：
```powershell
python tools/build_gate.py --gradle "D:\Gradle\bin\gradle.bat"
```
路径需替换，JDK 21 和项目依赖必须可用。不要在构建失败后安装旧 JAR。
成功后使用 neoforge-1.21.1/build/libs 中唯一符合本版本身份的运行 JAR。
游戏内 `/skylyn version` 应显示 M72e / 0.1.0-alpha.72.4。

## 一次综合观察
- 普通难度、自然树木（含较高树）、水源、草地、可见裸露石头/矿物；mobGriefing=true。
- 游戏 JVM 参数添加 `-Dskylyn.research.snapshot=true`，不是游戏内命令。
- 在新世界执行 `/skylyn spawn_survival 16 full`（延续之前16名成员的规模；若电脑资源紧张可先4名）。
- 召唤后不下达采集、移动、合成等命令，观察自治过程。先记录至少与旧日志相近的约5000个游戏tick；自然作物成熟需要更多时间，未出现成熟机会不能算失败。
- 不需要逐个验证每项功能。若发生明显卡死、越权、物资异常、崩溃或连续死亡，保存日志并结束即可。
- 可选独立测试世界中观察自然致死伤害与重生；不要在正式存档测试。现阶段是取消致死事件并原实体恢复，而非通用的死亡后重建，不保证覆盖所有伤害来源。没有安全已加载出生站位或授权失效时仍走正常死亡，可能掉落。

重点观察：
1. 停滞、乱走：是否存在明确任务目的；探索是否发现有用新信息；不能将低探索比例单独视为通过。
2. 连续采集：是否复用/延伸垫脚平台、连续采集、最终落地；是否互拆或留下支撑；检查实际树木是否完整采集。单个批次6块及支撑5格只是上限。
3. 基地：是否集中建设、访问空间是否保留、实际箱子库存是否与分类和容量匹配；空分类仓不能自动判失败。
4. 农业/矿物/生产：真实种子获得、农具、耕地、播种、成熟收获、工具能力、原生合成及熔炼；有环境机会才判断。
5. 重生：位置靠近原召唤点、背包/装备保留、原租约不延长、没有双实体或旧任务重放。

## 日志
上传新的 debug.log 或 latest.log（开启研究模式时优先完整 debug.log），以及简短的可见现象。构建失败只需上传 build.log/终端错误。
可离线生成概览：
```powershell
python tools/settlement_evidence.py "D:\Minecraft\logs\debug.log" > M72e-summary.json
```
保留原日志，概览不能代替原始证据。
如已安装独立 NeoForge 服务端模板，也可使用：
```powershell
python tools/playability_suite.py --template "D:\NeoForgeServer" --output "M72e-results" --execute-disposable-worlds
```
输出目录必须新建，工具复制模板 libraries/EULA、使用独立世界，默认1/4/16成员各24000测量tick，构建失败不启动世界；请先检查模板路径及可用磁盘空间。详细参数见原 M71E-TEST.md（其中历史版本号不再适用）。上传生成的 evidence.zip 即可。
现有运行窗口门仍要求无提前撤销/重复注册；成功的实验重生也可能使无中断窗口门不通过。重生证据单独呈现，不降低原门槛。自动工具的 autonomy_pass 始终为 null。
