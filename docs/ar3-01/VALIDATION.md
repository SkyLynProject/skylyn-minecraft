# AR3-01 实际验证
- 父工程 ZIP `skylyn-minecraft-ar3-00.zip` SHA256 `eb76e32f0f1a1cfc7feadfe2c9c548911d80de662949635df57743b97661baf4`；Git父提交 `f42ca96344b7ded6d7e5dbf044b9752ff3d36a97`。
- 设计仓库 SHA256 `088fffd09e1f8e0096ff0e10cfdd73ef32569e9e5fe8b0f5d32c436f0ff9b478`；实际skill查询4项全部成功。
- 本地NeoForge sources jar `neoforge-21.1.251-sources.jar` SHA256 `39b7c03467c5ebb54dbe70eeaa946680ee679f03daaa7a51333609e23aa8f36b`，核对PlayLevelSoundEvent事件及getters；非项目目标宿主类型编译。
- javac --release 17 编译全部核心和测试源码通过；143/143独立java -ea测试程序通过。新增 DirectionalPerceptionSmoke 测几何方向、转头边界、可见patch、树冠关系、声学近似及过期，不是实际Minecraft视线或声源事件测试。
- Python 120/120通过，新增3项感知计数、缺测、无效记录与增量检查。
- Parsed 345 Java sources; syntax errors=0；仅语法解析。
- 版本检查通过；离线Gradle wrapper前置检查实际BLOCKED（发行包未缓存）。无运行JAR，C2/E1/E2未测。没有在本环境启动服务器或证明FPS、CPU、视觉正确性、采集改善。
- 无远程推送；源树身份将在交付Git记录中保留。
