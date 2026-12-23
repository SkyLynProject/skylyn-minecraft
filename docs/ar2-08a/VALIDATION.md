# 实际验证记录

- 输入 AR2-07 SHA256: e55c76f05486a97fd8b9f898201890d61621a73dde83b4f15655bf370681f0a1；父提交 0fcc8ad5af36c578c2c9408ec5706ed913a2b5b6。
- JDK 21.0.12.1；Gradle 安装及缓存缺失。
- `python tools/build_gate.py --offline --receipt ...` 退出2：Java 137/137、Python 103/103通过，offline wrapper distribution not cached。最后一次诊断调整后重新运行全 Python 103/103。
- `sh ./gradlew --version` 实际退出 1：下载入口已改为官方 Gradle 8.10.2，环境 `UnknownHostException: services.gradle.org`。没有取得发行包；未进入 NeoForge 类型编译。
- Wrapper JAR SHA256 与官方 Gradle 清单一致，发行包校验值已配置。没有下载或验证发行包本体。
- Parsed 334 Java sources; syntax errors=0。仅语法，不证明宿主类型正确。
- 最小 runner 只读 preflight 使用临时模拟目录结构实际通过；没有启动 Minecraft。四项新增 Python 测试覆盖 Wrapper 固定校验/离线拒绝、夹具初始化、缺少独立证据/超时判据及变更归因边界。
- Git diff check 无错误。C1 仅核心/工具有限回归；C2/E1/E2 UNTESTED。完整阶段未通过，没有新 JAR 或真实游戏成果。
- Python 启动时无关 spreadsheet warmup 警告未影响 unittest 结果。
