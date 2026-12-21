# AR2-06 实际验证

父提交 `b261d920afb26901b4ed939f0a18f247e75d37a9`；输入 ZIP SHA-256 `b927d7e722a5c9a299b9c4b384362e228f63aa7c9cc8d6963c2c109fd62bf705`。

- `python tools/build_gate.py --offline` 实际执行：Java 核心 136/136，Python 97/97，完整门禁退出码 2：Gradle 不可用。新增一项核心程序（含磁盘实际读写）、两项合成日志测试。启动时无关 spreadsheet warmup 错误未影响 unittest OK。
- Parsed 332 Java sources; syntax errors=0（仅语法，不证明 NeoForge 类型编译）。
- `git diff --check` 无错误。
- C0：限定切片实际源码映射；C1：核心与合成日志 PASS；C2/E1/E2 未运行；未生成 JAR，未测真实宿主重启、死亡、载具、性能或游戏成果。
- 保留原 Git 历史、冻结规范及 AR2-00—05 工程记录，不推送远程。
