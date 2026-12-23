# 实际验证记录

- 输入 ZIP SHA256 `d4b0826f6681235e4919d96b365e86bdb43b295e7b45c456689f8bb25a34dbe4`；父提交 `257b1d40df4df0a5d188a680f29c1b826cc15b5e`。
- 实际执行 `python tools/build_gate.py --offline --receipt ...` 退出 2：Java 139/139，Python 107/107；Gradle Wrapper发行包未缓存，Host类型编译BLOCKED。
- Parsed 338 Java sources; syntax errors=0；仅语法解析。
- 新增 `WorkshopShelterSmoke`：四朝向几何、30块、空入口/站位、实际效果记账契约及未知审查；不是Minecraft建设测试。
- 两项Python测试：方块与圆石扣除、水桶前后交换/负例。不是实际源转移或世界运行。
- Python无关spreadsheet startup warning不影响unittest OK。Git diff check通过。
- C1仅上述核心与工具有限验证，C2/E1/E2 UNTESTED。没有真实JAR、自然环境运行、战斗、房屋完工、水源搬运、农业收成或多成员成果。旧规范与开发记录保留。没有远程推送。
