# 实际验证

- 输入 ZIP SHA256 `97d858a8d0fd842e0a1ad81851d135a2c9a552edd6141b4ae84dba412d61c0fa`；父提交 `eb30376be04ec744208a7c603d4fed72d09d7f95`。
- `python tools/build_gate.py --offline --receipt ...` 实际退出 2：Java 核心 138/138，Python 105/105；Gradle 离线发行包未缓存，完整宿主构建 BLOCKED。前轮已实际尝试 Wrapper bootstrap，DNS 不通；本轮未再声称联网成功。
- Parsed 336 Java sources; syntax errors=0，仅语法解析，不是 NeoForge 类型验证。
- 新增核心程序 `SurvivalDevelopmentSmoke` 测试农业桶门槛、已存在地块目标保留、同种再生/损失记忆、8节批次；扩展 ExpeditionHintsSmoke 验证精确铁资源类型与一般矿物兼容；两项 Python 夹具测试。没有运行真实世界。
- C1 仅上述核心及工具回归 PASS；C2/E1/E2 UNTESTED。所有新 Host 路径仍需类型编译、原生准入和实际成果验证。
- Python 无关 spreadsheet startup warning 不影响 unittest OK。
- 冻结设计及既有工程记录保留。无远程推送。
