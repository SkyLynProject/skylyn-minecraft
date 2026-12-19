# M70a → M70b 分级验收流程（宿主阶段未执行）

需要 Python 3.10+、JDK 21、Gradle 8.12.1（沿用先前构建脚本建议）、NeoForge 1.21.1 / 21.1.200 测试服务器。仅在独立可丢弃世界测试，保留用户原世界。

## G0 核心
从源码根目录：
```
python tools/build_gate.py --core-only
```
核心及工具测试失败则停止，不进行宿主部署。

## G1 宿主构建
```
python tools/build_gate.py
```
或原 Windows PowerShell `./build-host.ps1`。仅将本次通过构建、身份核验且记录 SHA-256 的 JAR 安装到独立服务端 mods。若使用 `--verify-only`，结果只是已有文件的身份检查，不证明它是本次构建产物。

## G2 自动运行窗口
安装 NeoForge 服务端并自行接受 EULA；不在正式存档执行。例：
```
python tools/server_research.py --server-dir /path/to/disposable-server --disposable-test-world --actors 4 --profile full --ticks 24000
```
控制台只负责配置测试、召唤和关闭服务器，不指挥成员日常工作。
保留 manifest.json、server.log、summary.json。窗口通过要求登记人数、委托、组别、无提前撤销、采样人数和运行时长均符合，且服务端正常退出。默认 24000 server tick；计时从完整登记后的首个 PERF 样本开始。窗口通过不能判为自治通过。

## G3 自治效果（M70b）
当前未自动实现独立的世界/库存核验。按照实际证据检查：
- 采集真实物资、真实入库、真实生产、种植再生，和持续性任务；
- 需求缺货、合法现有物资、材料不足、请求取消及权限限制；
- 发现未知结构时事实更新与任务授权分离；
- 玩家改动区域、仓库身份变化、服务器重启不重放旧授权；
- 安全抢占后继续合法任务，而非无条件重放。
需要外部观察/快照；不要仅以 EFFECT_OBSERVED、MISSION_ACCEPTED 等日志计数判定通过。

## G4 长期性能与优势（M70c）
1、4、16 成员；固定世界种子、起点、配置、硬件，至少两次独立运行。记录服务器 MSPT/TPS、mod hook 开销、规划队列、成员数量、有效工作比例、资源净增量、饥饿与停滞、合法玩家援助及区域破坏。
SKYLYN_PERF 的 mod_avg_ms 只代表本 Mod hook 开销，interval_ms 不是严格 MSPT。
生存、产出和成本的阈值需根据实际对照数据建立，而非本轮虚构性能指标。
