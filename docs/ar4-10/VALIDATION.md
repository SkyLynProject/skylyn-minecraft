# 实际验证
- 父归档 `skylyn-minecraft-ar4-09.zip` SHA256 `a480a430156608814c248226e835519682d7fe64f5bc35b70bd4837366a026a8`，父提交 `50b6eb4a0969c3023d85df5f0169a70bb695619a`。
- 实际 `python -S tools/build_gate.py --core-only --receipt ...` 退出0；Java core153/153、Python133/133。Python 环境启动曾输出与 artifact_tool 表格预热有关的警告，测试进程仍退出0且全部测试通过。
- 新增既有 EngineeringLifecycleSmoke 的移动结果、时态、重叠工程、原子历史恢复负例；新增5项合成验收收据测试。
- Parsed 364 Java sources; syntax errors=0；仅解析，非宿主类型编译。
- 版本检查 PASS；实际离线 Gradle 前置检查 BLOCKED（发行包未缓存且无已安装 Gradle）。未产生运行 JAR。C2/E1/E2、实机表现、持久化原生重启和对照性能均 UNTESTED。
- 已读取设计仓库 canonical CONTRACTS/INVARIANTS/L0-SDK，记录 SHA256；仅局部职责复查，未宣称全面合规。
- 已重新运行历史 AR3-07def debug.log 的 AR4 诊断：14078行、810决策、602 SCOUT（409资源交通/75地区交通/118调查）。不属于本版实机测量。
- 无远程推送。所有比较、维修和自治验收结果未编造。
