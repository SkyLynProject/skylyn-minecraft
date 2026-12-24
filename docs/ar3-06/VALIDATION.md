# 实际验证记录
- 父归档 `skylyn-minecraft-ar3-05.zip` SHA256 `2d87f52db29d72fcdf35a66064b9f84da121745cf0dd05eabaf8d3bcf3928149`；父提交 `91252cba32e076d224032b92cef0d95cc9ce930a`。
- 设计库SHA256 `088fffd09e1f8e0096ff0e10cfdd73ef32569e9e5fe8b0f5d32c436f0ff9b478`；实际skill查询4项成功。
- javac --release 17实际编译全部核心及测试；148/148独立java -ea程序通过。新增CollectiveConstructionSmoke验证同使命实际收货、跨成员/异仓库/错误数量拒绝、重复效果拒绝、有限4轮请求、真实形状工程回执/材料/剩余格。并非实际Minecraft原生测试。
- Python unittest 120/120通过。
- Parsed 351 Java sources; syntax errors=0；仅语法检查。
- 版本检查PASS；离线Gradle wrapper前置检查实际BLOCKED（发行包未缓存）。完整NeoForge类型编译、运行JAR、真实C2/E1/E2均未执行。
- 未实际启动服务器或证明完整建筑、农林矿循环、多成员产出、注意力及性能改善。无远程推送。
