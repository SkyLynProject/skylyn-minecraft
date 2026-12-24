# 本地实际恢复实验

1. AR3-00完整仓库包含Git历史，运行版本仍为09f；保留原运行行为以免混合变更。使用真实JDK21与Gradle8.10.2、NeoForge 1.21.1已安装依赖。
2. 先构建：`python tools/build_gate.py --gradle wrapper --require-clean-source --receipt D:/SkyLynTests/ar3-build.json`。凭证目录建议在仓库外。已具备全部依赖时加`--offline`。新选项要求真实重新构建和构建前后相同clean Git commit/tree，不能配合verify-only/core-only。忽略的本地配置、依赖、工具链仍需独立记录；不是密码学供应链证明。
3. 使用现有`minimal_suite.py`进行CX0、CX4、CX5隔离测试，先CX0。详细见docs/ar2-08a/08a-local-run.md。它们仍需人工核对原生输出，不能替代正常世界。
4. 单Actor自然世界预检（不启动）：
```
python tools/playability_suite.py --template "D:/NeoForgeServer" --output "D:/SkyLynTests/AR3-00-N1" --actor-counts 1 --require-clean-source --ticks 24000 --seed 7142026
```
同命令追加`--execute-disposable-worlds`才执行。模板必须已安装且已接受EULA，输出须新建，不复制既有存档。测试工具重新构建，构建失败不启动。新增build-receipt.json随evidence.zip保存。初次A/A建议相同配置两次（--repeats 2），不要先跑16人掩盖单Actor问题。
5. 对实际输出的单Actor run目录执行：
```
python tools/recovery_audit.py --run-dir "D:/SkyLynTests/AR3-00-N1/runs/n1-r1/<actual-run-directory>"
```
工具复用原真实窗口与效果证据门禁，检查同一Actor的原木取得、木板、工作台制造/放置、镐、圆石、熔炉制造/放置、铁锭收取的观察序列。按同组身份和真实时间排序，检查决策、唯一终端、设施登记及熔炼批次。序列不是强制玩法顺序，不证明材料血统、初始空手、可用设施或完整能力；合法替代路径另行人工核实。缺测/重复/不合格窗口不能用零或成功代替。退出0仅报告可审查序列，非自治验收。
6. 历史日志诊断：`python tools/recovery_audit.py --historical-log debug.log`，不用于严格成对性能比较。
7. 上传实际build-receipt、evidence.zip及必要的完整构建错误。普通调试日志若没有SKYLYN_EFFECT/STATE，仍可诊断但不能独立验收。无需上传整个游戏目录或旧存档。

当前所有新真实实验未执行；下一轮AR3-01只改感知机制，按同一恢复基线测试，避免同时改任务选择、感知和清障。
