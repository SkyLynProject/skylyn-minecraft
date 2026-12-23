# AR2-02 实际验证记录

父提交 `777b9b4974a058c40245fc168998fcba9c82e380`；输入 ZIP SHA-256 `242b227a1e58c1340ce6c885be64f1586922d977d86ffa5cdba77ac42064a5a1`。

- 实际执行 `python tools/build_gate.py --offline`：132/132 Java 核心程序，88/88 Python 工具测试，完整门禁退出码 2，Gradle unavailable。启动工具的无关 spreadsheet warmup 错误不影响 unittest OK。
- Parsed 321 Java sources; syntax errors=0（仅语法解析，不证明 NeoForge 宿主类型正确）。
- `git diff --check` 无错误。
- C0：记录真实代码路径及逻辑状态所有权。C1：有限组织承诺、意图条件、宿主交互 Mock 和日志契约测试 PASS。C2：未运行，完整构建 BLOCKED；无可执行 JAR。E1/E2：未运行。无新的真实游戏或性能结果。
- 新增稳定组织存根与条件意图；接入真实主工作台路径；新增受控 CX0 初始化入口与分析器；更新版本；旧文档与提交保留。未改冻结规范，未引入第三方依赖，不推送远程。
