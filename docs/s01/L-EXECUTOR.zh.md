# S01-L 下游 Agent 执行指令（原生 Tick Sprint）

你的任务仅是安全地应用源码、实际构建、固定场景实机、收集完整证据并打包回传。不得自行修复智能、改验收条件、注入任务/物资、改正式服或把模拟结果当实机。源码候选 S01-L / 0.4.0-alpha.28。不需要玩家客户端。

## 1. 应用和环境核对

- 优先使用完整 L 源码的新目录；若已有**原样 S01-G**，用 G→L 累计包；若已在**原样 S01-K**，用 K→L 直接包。解压补丁到独立目录，先执行 `python apply_s01_l.py --repo "<源码根目录>"`，无冲突才添加 `--apply`；再次执行应为 0 files。未知修改停止，不强制覆盖；保留原始工作区和失败证据。
- 必须使用 JDK21（JAVA_HOME、PATH 中 java/javac），Python3；Gradle wrapper 8.12.1、NeoForge 1.21.1 / 21.1.200。指定已经安装了 NeoForge 专服依赖、EULA 已被接受的模板目录，不是现有生产服。Runner 复制必要运行文件至独立实例，不复用世界。使用独立本地端口，确认磁盘与书写权限。先验证路径。
- 不拿旧 JAR 试跑；不得使用 `--use-built-jar` 跳过完整构建。如果本地已有离线缓存才添加 `--offline`；没有依赖可按原项目方式初始化。构建失败原样归档，不改智能代码来消除报错。

## 2. 推荐：不用 OP，直接一条命令执行

从 L 源码根目录，先运行以下预检（不创建、运行世界），替换路径：

```sh
python tools/playability_suite.py --template "<独立NeoForge模板目录>" --output "<全新输出目录>" --actor-counts 16 --seed 19970823 --ticks 24000 --repeats 1 --port 25576 --tick-mode sprint --gradle wrapper
```

核对 plan：16 FULL，seed 19970823，出生点 world_spawn（事先不指定 x/z），radius24，24000 measured ticks，tick_mode=sprint，新的 survival 世界。实际执行使用**另一个未使用的输出目录**（或确保预检没有占用目标），加明确的执行参数：

```sh
python tools/playability_suite.py --template "<独立NeoForge模板目录>" --output "<全新实机输出目录>" --actor-counts 16 --seed 19970823 --ticks 24000 --repeats 1 --port 25576 --tick-mode sprint --gradle wrapper --execute-disposable-worlds
```

这条命令会完成构建、锁定源码输入和 JAR SHA256、创建独立专服、选择真实出生点、注册16名 Actor、采样、Sprint 和自动停止/归档。当前 runner 默认 realtime，必须明确传入 sprint。不要用旧运行脚本。无需从玩家帐号执行 /op；若 runner 自己没启动 Sprint，检查 console-commands.jsonl/server.log 里的真实拒绝或无确认，不擅自改权限代码、回退 realtime 或伪称加速完成。

## 3. 为什么你之前的 /tick 无法执行？如何操作？

Minecraft Java 1.21.1 的 tick 命令要求命令权限等级 3，普通玩家及等级2 OP 无权执行。**专用服务器本身的控制台已经具有必要权限**。在本方案中 Python 的 subprocess stdin 就是专服控制台，输入原生命令时不加前导斜杠：

```text
tick query
tick sprint 24200t
tick query
tick sprint stop
```

实际 runner 先等待 FIELD_START、16 个身份注册和第一份 PERF 记录，才执行 sprint；24000 是测量预算，额外200 tick 是发送/反馈的余量，不能把24200算成验收长度。若首个 PERF server_tick 为200，终点必须是24200，连续每100tick一份样本，终点后停止 sprint 和服务器。记录真实反馈与精确测量边界。禁止一启动就 sprint、用墙钟20分钟替代 tick 数、达到命令输出但没有实际采样就宣称完成。手工运行只有满足同样身份、完整窗口、日志和构建证据才可另行审查，不是首选官方流程。

只有在确实需要操作**自己授权的独立测试世界中的玩家客户端**时才设置 OP：
1. 停服，在 server.properties 设置 `op-permission-level=3`，保存并重启专服。
2. 对已经存在于 ops.json 的 OP，仅改变默认属性并不一定更新原记录。使用专服控制台 `deop 玩家名` 后 `op 玩家名`；或停服后只将该已授权玩家现有 ops.json 记录的 `level` 改为 3，保留 UUID、name 和 bypassesPlayerLimit，再重启。不要给公共/生产世界或陌生玩家提权。
3. 玩家聊天栏执行 `/tick query` 检验（控制台是 `tick query`）。随后按上面的测量流程使用 `/tick sprint 24200t`、`/tick sprint stop`；测试完移除不再需要的 OP。正常流程不需要此三步。

Sprint 尽服务器可能快地执行模拟 tick；24000 tick 在 20 TPS 下是20分钟，在实测100 TPS 下约4分钟，实际速度取决于机器和工作量。不同于 `tick rate`（修改目标 tick rate）。不使用 tick freeze、升高 randomTickSpeed、tick rate 10000、time set、give、teleport 或替换地形等干预。保持原试验规则，捕获真实世界/game tick 与 server tick 一致推进；不要将加速后的墙钟、TPS 与原速版本成绩直接比较。

参考：Mojang Java 1.20.3 发布说明（Tick command） https://www.minecraft.net/en-us/article/minecraft-java-edition-1-20-3 ；Minecraft Wiki（命令权限/参数） https://minecraft.wiki/w/Commands/tick ；https://minecraft.wiki/w/Server.properties ；https://minecraft.wiki/w/Ops.json 。

## 4. 证据与回交

- 输出目录下 suite-results.json、acceptance-review.json、evidence.zip；无论失败、部分运行还是正常停止，都保留原始 server.log、build receipt、命令及允许列出的 fixture 设置。
- 可复查：`python tools/ar4_acceptance.py "<实机输出目录>"`；如需再次导出到新文件：`python tools/s01_field_export.py --suite "<实机输出目录>" --output "<新的证据ZIP路径>"`。不需要维护者手工打包整个 Minecraft 世界；不要上传 libraries、assets、缓存或重复包。
- 回报真实版本/JAR/source hash、seed、真实 origin、radius、FULL、全部身份数、起止 server/world tick、241个完整采样（包括 baseline + 240）；实际 spawn、死亡/复活、食物/健康、农业、木材、石材、矿业工程、探索及基地/仓库的原生证据。
- 固定验收指标沿 PLAN.zh.md：至少32实际获取原木及32有效石材、至少2处新发现且利用的资源区域、有用基地及公共仓库各1、至少2种真实物资入库且跨 Actor 存取；有效工作及有证据的合理等待≥85%，无效闲置≤15%，未知单列。记录持续大面积无效闲置/停滞/拉扯/重复失败。ACTIVE_TASK、任务信用、预估在途、尝试及几何完成不等于实际效果；零下界也不自动意味着绝无产出。
- EVIDENCE_READY 不是自治 PASS，autonomy_pass=null 是正常的待研发端核验状态。没有完整实际 Host build + 证据窗口不得宣布通过。若不能完成，回传真实失败/停止原因与已产生的自动证据包。不换种子、不开额外场次、不改源代码来争取目标；原速历史 G 及 Sprint L 分开标注，不能据单次差异推出因果关系。
