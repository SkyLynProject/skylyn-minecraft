# 实际验证
- 父归档 `skylyn-minecraft-ar3-07def.zip` SHA256 `1b834923c7c192fc842980bdbc8b25d79b279cb71744d467ab50a0f6fb05a4aa`；父提交 `40af5f3f0cc3afba603a7841e65957d747977be1`。
- 设计库 SHA256 `ac041a6d0412246988c06c7113452b62044d81644be817afced7caf2effefa0c`；实际查询ORG-02、ORG-09、KNOW-01、ENG-13成功。
- 历史 `debug.log` SHA256 `2049a469521d18d59d58bac0b9958c28f042f74f8a12215766c2faa0d40db969`；14078行；新诊断已执行，raw state/effect均0，非原生验收。
- 实际javac --release 17编译全部核心/测试；151/151独立java -ea程序通过。新增CollectiveKnowledgeSmoke覆盖真实组织档案磁盘保存/读取、schema 2兼容、旧事实与现时态隔离、路线范围/过期、CRC、时间/范围非法、调查上限、有限工具目标；并非Minecraft原生行为测试。
- Python 126/126通过，新增2项标签分类与去重/缺测检查。
- Parsed 357 Java sources; syntax errors=0，只证明语法解析。
- 版本检查PASS；离线Gradle前置检查BLOCKED（发行包未缓存），无完整NeoForge类型编译或运行JAR，真实C2/E1/E2、服务器重启、产出、调查效率及协作效果UNTESTED。
- 无远程推送。没有新版本真实游戏测试或任何虚构性能对照。
