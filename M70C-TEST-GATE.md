# M70c 使用与真实验收门

## 1. 编译
源码根目录，JDK21 / Gradle / Python3.10+：
```
python tools/build_gate.py
```
只安装通过本次构建及 JAR 哈希校验的文件。当前压缩包不是可安装 JAR。

## 2. 单次实验先行
在独立、已接受 EULA 的 NeoForge 21.1.200 测试服务器运行：
```
python tools/server_research.py --server-dir /path/to/test-server --disposable-test-world --actors 4 --profile full --ticks 24000
```
测试用独立世界、隔离外部玩家（建议本地绑定或防火墙），避免修改正式存档。运行会创建强加载及召唤实体。返回0只表示运行窗口与状态覆盖门通过。
```
python tools/longitudinal.py /path/to/run-directory
```
核对资格、采样状态、真实库存及阶段耗时；检查 `autonomy_pass` 仍为 null。保留原日志。先确认单次试验的编译、初始化、采样及停止过程无误，再跑矩阵。

## 3. 规模对照实验
复制 `tools/matrix-plan.example.json` 为本地计划，按文件相对路径填写6个不同的已安装测试服务器目录。所有目录需要相同、明确非零数字 level-seed、相同 server.properties 文件（含相同的 level-name）、相同 mod/JVM 参数及配置；每个目录不得已有 level-name 指定世界。使用同一台机器，逐次执行，确保无其他玩家进入。工具不安装服务端，不克隆、不清除或覆盖存档。默认仅预检：
```
python tools/research_matrix.py --plan /path/to/plan.json
```
显式执行（输出目录必须不存在且与服务端目录分开）：
```
python tools/research_matrix.py --plan /path/to/plan.json --output /path/to/matrix-results --execute-disposable-worlds
```
每次运行子目录保留 manifest.json / server.log / measurement.log / state.jsonl / summary.json；矩阵总目录保留 matrix-plan.json / matrix-results.json。全部重复试验通过证据门才汇总完整对照；失败保留，不补造数据、不自动清理世界。若要复跑，应另准备独立的新目录。

## 4. 研究验收要求
- G1 宿主编译、JAR身份通过；G2 真实运行、状态及阶段耗时连续覆盖；G3 真实效果专项；G4 长期对照。
- 关注健康、饥饿、任务停滞、实际物品向量、设施、农田、单位成员成本，不按事件数量或所有物品总数推断优势。
- 单独验证采集入库、物品拾取、饥饿抢占后继续工作、共享设施、多成员协调、援助请求真实交付、玩家建造保护、重启恢复。无玩家矩阵无法完成全部验收。
- 真实 MSPT/TPS、后台规划耗时和独立世界审计仍需要外部测量；不把 mod hook 平均耗时或 tick 间隔直接当作 MSPT。
