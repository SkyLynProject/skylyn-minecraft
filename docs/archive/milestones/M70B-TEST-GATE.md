# M70b 运行及证据门（未实机执行）

1. 在 JDK 21 / Gradle 环境运行 `python tools/build_gate.py`，验证本轮 JAR 身份及 SHA-256。
2. 将唯一通过构建的 JAR 放在已安装 NeoForge 21.1.200、已接受 EULA 的独立可丢弃测试服务器 mods/。
3. `python tools/server_research.py --server-dir /path/to/disposable-server --disposable-test-world --actors 4 --profile full --ticks 24000`
4. 工具自动启动、强加载测试区域、召唤、采样、停止服务器；不控制 BOT 的日常行动。输出 manifest.json、server.log、summary.json、state.jsonl。
5. 必须同时满足 runtime_window_pass 和 native_state.state_coverage_pass 才返回 0。返回0仍不代表自治验收通过。核实成员最低健康/饥饿、营养、任务、库存、实际设施与作物；不可将缺失仓库记为0或把跨时点差值认定为因果生产。
6. 合成专项：普通生产及玩家请求驱动合成；在准备至提交阶段分别测试任务取消、使命替换、规则变更、库存及储备变化、工作台撤销、目标输出容量不足。核对真实输入/输出及授权，不得重复提交。现有自动 runner 无真实玩家交互，需要另外搭建合法玩家试验。
7. M70c 前必须记录真实构建和服务端运行证据；1/4/16 成员相同条件比较，不以日志数量代替优势。
