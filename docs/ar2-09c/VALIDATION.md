# 实际验证记录
- 父源码 d7870f3d16ecf0a897f38c76dc2bb2848c171e37，输入ZIP SHA256 626a572e80496ff9f021675647b2489920f962cf341181e5dc196dd15c7ba494。
- javac --release 17 编译全部核心及测试源码成功。独立 java -ea 测试程序 141/141 全部通过。新增 PurposeContinuitySmoke：首次sector与缓存淘汰、同条件去重、真实相关helper效果、旧/无关/零credit/重复拒绝、请求方无额外credit、分派优先及探索fallback。测试为离线真实代码验证，不是Minecraft实机。
- Python unittest discover 110/110通过。无关 spreadsheet warmup warning 未影响实际结果。
- Parsed 342 Java sources; syntax errors=0；只语法，不是NeoForge类型验证。
- 版本检查及离线Wrapper前置检查实际执行；Gradle发行包缓存缺失，Host BLOCKED。没有新JAR。C2/E1/E2 UNTESTED。
- Skill实查及设计原文核对，未运行来源候选及原生对局。08i历史失败日志统计保存在baseline.json，不包含原始私有日志。
- 无远程推送；没有声称恢复能力或改善强度。
