# 实际执行的验证
- 基线 archive: AR4-11a，父提交 927e2176b8afaa7ad93eb22b41620c3be0ea13af；此次未使用早期缺失的原始仓库，也未将历史 AR4-10/AR3 日志当成新版本运行成果。
- 当前容器有 JDK 21.0.13.1 的 jdk.compiler 模块，但没有 javac 启动器与 --release 17 所需的 ct.sym，因此原始 build_gate.py --core-only 无法完整原样执行。未修改该构建门槛。实际用 `java -m jdk.compiler/com.sun.tools.javac.Main -source 17 -target 17` 编译整个 core 主源码及测试，然后运行所有测试 main（断言开启、java.io.tmpdir 指向可写目录）。155/155 PASS。该兼容编译对 Java 17 API 签名没有 --release 17 的完整验证能力。最后扩充 TerrainRouteSmoke 后重新编译及执行该测试，PASS。
- `python -S -m unittest discover -s tools -p 'test_*.py'`，133/133 PASS，最后一次执行同样通过。
- 使用 JDK compiler API 的 JavacTask.parse 检查 core 与 neoforge Java 源码 369 文件，零语法错误。仅语法，不是 NeoForge 类型检查。
- 版本一致性检查通过。离线完整宿主构建 BLOCKED：Gradle 8.10.2 发行包缓存不存在，未完成宿主类型检查、JAR 打包及实际服务端测量。不宣称通过本地标准构建门槛，不提供未经构建的运行 JAR。
- 新增回归覆盖相邻步候选费用排序、未知及背离目标排除、向上替代、尝试预算及重复抑制、组合清障后填坑、返程失败后的重新开放须经确认的改变、地形效果禁令、工程材料精确扣减/旧值/重复回执、求救通知时效与清除。宿主真实执行路径仍需 FIELD-TEST.md 的正反例验证。
- `git diff --check` 通过。交付完整本地 Git 仓库，无远程推送。
