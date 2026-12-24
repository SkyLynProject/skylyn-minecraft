# 实际验证
- 父归档 `skylyn-minecraft-ar3-06.zip` SHA256 `b53a635096a18a64b00a2617f14778b99e85194ca101712860cbd6b8e319ae47`；父提交 `f9f77a0cc27cf7c5b7d22575d2ac9c949014b21a`。
- 当前设计归档 SHA256 `ac041a6d0412246988c06c7113452b62044d81644be817afced7caf2effefa0c`；实际查询EXEC-01、LIFE-04、ORG-09、ENG-13成功。
- 当前实机参考日志 `debug.log` SHA256 `319d1423a2097ec1d077b7c62e7a10cacf48a80ff910a8bfc22d62aecf27a904`；25368行，含AR3-06 16/16 FULL召唤报告。候选未运行，不与此报告进行虚构量化对照。
- javac --release 17实际编译全部核心和测试，149/149独立java -ea程序通过。新增Recovery07Smoke检查下降几何、已观察空气与移除分离、项目身份、确切未建成选址释放、注册/未决保护和400tick暂缓。不是Minecraft原生效果测试。
- Python unittest 120/120通过。
- Parsed 352 Java sources; syntax errors=0；仅语法检查。
- 版本检查PASS；离线Gradle wrapper前置检查BLOCKED（发行包未缓存）；没有完整NeoForge类型编译或新JAR。真实C2/E1/E2均UNTESTED。
- 未证明实际头部、拾取、清障、挖掘、设施修复、生产和性能改善。没有远程推送。
