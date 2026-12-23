# 实际验证

- 父归档 `skylyn-minecraft-ar3-01.zip` SHA256 `0a4bd24f5acc3ab2179302a0424d25fe5bc9c0cf76d4c31a3cece858293eb352`，父提交 `a9df29895239abb77361bf84ed6d2823e42af10d`。
- 设计仓库SHA256 `088fffd09e1f8e0096ff0e10cfdd73ef32569e9e5fe8b0f5d32c436f0ff9b478`；实际skill查询4项成功。
- javac --release 17 编译全部核心与测试源码成功；144/144独立java -ea测试通过。新增TreeWorkEvidenceSmoke测试未知/已观察树干、清障/观察去重与边界、8格上限、真实drop身份释放契约。非Minecraft世界测试。
- Python unittest 120/120通过。
- Parsed 347 Java sources; syntax errors=0；仅语法。
- 版本检查通过；离线Gradle wrapper前置检查BLOCKED（发行包未缓存）。未完成NeoForge类型编译、没有新JAR、C2/E1/E2 UNTESTED。
- 未进行真实整树、障碍、材料、平台、撤权、性能或自然生存实验。未宣称强度改善，未远程推送。
