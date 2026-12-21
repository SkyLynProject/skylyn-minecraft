# AR2-01 验证记录

- 父提交：389bcf15401bd40b71f3408da8e0e1c51e07350c。输入 ZIP SHA-256 `4afd31fb4ce3415dde4cc792b0f89147cf25101f8a40b24cc454b9f74014ecd4`。
- 实际执行 `python tools/build_gate.py --offline`：Java 核心 131/131，Python 工具 85/85，完整门禁退出码 2（Gradle 不可用）。新核心测试与四个合成证据测试均包含在计数内。Python 启动时无关 artifact_tool warmup 错误未影响 unittest OK。
- Parsed 318 Java sources; syntax errors=0（语法解析，不是 NeoForge 类型编译）。
- `git diff --check` 无错误。
- 宿主类型编译、运行 JAR、原生事件取消、真实 C2、性能 E1 未执行。未宣称原生放置等价或实际自治改善。
- 改动范围：1 个核心契约、1 个核心测试、1 个宿主适配器、现有实际共享工作台分支接入；日志分析及测试、版本同步、工程记录。未改冻结规范；未引入或复制第三方实现；未远程推送。
