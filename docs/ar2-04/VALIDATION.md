# AR2-04 验证记录

父提交 `c392cada0a325987c570cde0ce67ffcecd0754bf`；输入 ZIP SHA-256 `35d913488bde4ff184c8b58398e694aa3fee623d521f1a6116f8d2a73f67c4f0`。

- 实际 `python tools/build_gate.py --offline`：Java 核心 134/134，Python 93/93；完整门禁退出码 2，Gradle 不可用。新增一个核心测试程序、两个 Python 合成证据测试；此前回归继续通过。Python 启动时无关 spreadsheet warmup 错误未影响 unittest OK。
- Parsed 327 Java sources; syntax errors=0。仅语法解析，不是宿主类型编译。
- `git diff --check` 无错误。
- C0：首批实际路径已记录。C1：上述有限核心契约和合成日志测试通过。C2、E1、E2 未运行；未生成 JAR、未测真实宿主、性能或完整游戏结果。
- 全部历史、AR2-00—03 工程记录和参考规范保留，不改冻结规范，不推送远程。
