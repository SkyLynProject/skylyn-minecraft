# AR2-07 实际验证

父提交 `3b1b28c2582766a6bc571f9a869bedf31b4e8ab6`；输入 ZIP SHA-256 `594a57b8d23e704e3ca6990628f3e3e579ed98aa3639160437176587e64771bb`。

- 实际 `python tools/build_gate.py --offline`：Java核心 137/137，Python 99/99；完整门禁退出码 2（Gradle 不可用）。一项新增 Java 测试程序，2项 Python 测试。启动时无关 spreadsheet warmup 错误未影响 unittest OK。
- 最后仅调整原共享 cognition worker 上限数字（4→2，配方通道2）；最终 Parsed 334 Java sources; syntax errors=0。语法解析不等价于 NeoForge 类型编译。
- `git diff --check` 无错误。C0：有限切片源码映射；C1：上述实际核心/线程测试及合成日志 PASS；C2、E1、E2 未运行。
- 没有 JAR、真实 Host 性能或产出对比，不证明完整实时截止、完整公平调度或全部规则更新安全性。冻结规范与先前工程记录保留。
