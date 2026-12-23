# 实际验证记录
- 父归档 `skylyn-minecraft-ar3-04.zip` SHA256 `88ad8ea7603f97b23bbef258228205313922e320032dec8eb8f00cb4f6d6edb8`；父提交 `439fe330e19511cd10c51bc57279d4c537031206`。
- 设计库 SHA256 `088fffd09e1f8e0096ff0e10cfdd73ef32569e9e5fe8b0f5d32c436f0ff9b478`；实际skill查询4项成功。
- javac --release 17实际编译全部核心及测试；147/147独立java -ea程序通过。新增ProductionContinuitySmoke核对真实形状的试验配方、首次due检查、装料扣除、同批次原生状态回执、重复/错误批次拒绝、保留中间产物和下一次合成。非Minecraft原生测试。
- 首次全量核心146/147（IncrementalRecipeSmoke站点门禁失败）；撤回过宽的dependencyHints修改，原测试未弱化，重新编译并全量147/147通过。
- Python unittest 120/120通过。
- Parsed 350 Java sources; syntax errors=0，仅语法。
- 版本检查PASS；离线Gradle wrapper前置检查实际BLOCKED（发行包未缓存）。无完整NeoForge类型编译、运行JAR、真实C2/E1/E2。
- 未执行实际服务器、原生炉子及单Actor生存实验，未证明真实产出、注意力或性能改善。无远程推送。
