# 实际验证
- 父归档 `skylyn-minecraft-ar4-03.zip` SHA256 `d4247dcfc62e05e89c7d20b539318a673820b70cece03d60d0dd896ac9ba5075`；父提交 `0720d349dfa9150a2b3bfab9b92e64c8e613a124`。
- 设计库 `skylyn.zip` SHA256 `ac041a6d0412246988c06c7113452b62044d81644be817afced7caf2effefa0c`；实际查询成功 KNOW-01、EXEC-01、LIFE-04、ORG-09、ENG-13；KNOW-04与ACTOR-04查询未命中，未假称读取。
- javac --release 17 编译全部核心/测试，152/152独立java -ea程序通过。新增EngineeringKnowledgeSmoke实际覆盖条件组合、资源输入扣除、未知/禁止/不可达、工具缺失、标准模板4旋转、4仓位及外壳净空、已定设施不兼容、空气推进、当前列与支撑隔离、矿道退路未知/阻塞及几何核对。
- Python unittest 127/127通过，新增工程报告分类测试。
- Parsed 360 Java sources; syntax errors=0，只证明Java语法，不等于宿主类型编译。
- 版本检查通过，Gradle离线发行包未缓存，完整NeoForge构建BLOCKED，运行JAR、C2/E1/E2、实际基地建设、原生矿道双向通行、实际性能UNTESTED。
- 本版未运行Minecraft，未证明新版本已经消除踱步或完成完整建筑。没有远程推送。
