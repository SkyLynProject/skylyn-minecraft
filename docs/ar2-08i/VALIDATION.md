# 实际验证

- 输入工程 ZIP `76bc8267d7d58bce01a6ef428be621d7ff4a34d74308edffc028844c6cbb66b0`，父提交 `b0b867da771ffce82ea441327efde6b350d415a7`。
- 完整 gate 初次运行受工具执行时间上限中断，未将中断记为通过。随后独立 `javac --release 17` 编译全部核心及测试源码成功；每个测试 main 使用独立 `java -ea`，两批各70个，140/140全通过。并非真实宿主。
- Python unittest discover 实际110/110，通过。新3项验证缺测/已观察零/当前可用结构证据；无关 spreadsheet startup warning 不影响结果。
- Parsed 341 Java sources; syntax errors=0。仅语法，未进行 NeoForge 类型验证。
- 版本检查通过；实际执行原离线 Wrapper 前置检查返回 BLOCKED（发行包未缓存）；未生成新JAR。C2/E1/E2 UNTESTED。
- CAP 来源原始测试、日志和候选实现未独立验证。仅采用合法摘要的语义方向。七份根文档哈希对照见 design-adoption.json。
- 实际 Git diff check，无远程推送。本轮未认证完整能力、跨项目通用性或冻结发布。
