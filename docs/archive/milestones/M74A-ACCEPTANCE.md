# M74 统一验收入口

当前状态：仅源码核心及工具验证通过。不要把下面命令的准备阶段或日志中出现动作名称视为自治能力通过。

## 构建
在项目根目录运行 `python tools/build_gate.py --core-only` 检查核心及工具。
有Gradle及NeoForge依赖环境时运行 `python tools/build_gate.py --gradle wrapper` 或 `python tools/build_gate.py --gradle <本机Gradle可执行文件>`。此前wrapper使用的本机分发地址仍保留；在其他机器请按本地环境配置。离线依赖已就绪时可加 `--offline`。
只有完整构建与JAR身份检查通过后才进入实机测试。

## 自动化隔离实机测试
使用独立NeoForge 1.21.1服务端模板（已安装libraries、已接受EULA），不会复制旧世界。先运行：
`python tools/playability_suite.py --template "D:\NeoForgeServer" --output "M74a-results" --ticks 24000`
检查计划后添加 `--execute-disposable-worlds` 实际构建并启动1/4/16 Actor对照世界。输出目录必须新建且与模板隔离。可通过 `--seed`、`--x`、`--z` 记录可比较地形；不要预设自然资源必然可用。最终保留 `evidence.zip`，其中包含构建日志、运行日志、清单、状态样本和分析结果。

手工日志可运行 `python tools/settlement_evidence.py debug.log`。新统计包括L2任务分布、终态过程收据、计划推进、空间布局和探索缓存信息。采样分布与事件数不得混淆；无记录代表未观测，不能宣布成功或失败。
真实验收必须核对有效世界窗口、任务实际效果、资源取得、农业续种、共享物资和可访问设施、闲置比例、计算开销，以及人类建筑保护。完整基础玩法验收在后续各能力补全后进行。
