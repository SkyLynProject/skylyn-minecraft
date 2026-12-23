# 本地实际构建与最小验收

## 1. 先构建（JDK 21，Gradle 8.10.2，ModDevGradle 2.0.107，NeoForge 21.1.200 不升级）

在仓库根目录执行：

```powershell
python tools/build_gate.py --gradle wrapper --receipt build-receipt.json
```

Wrapper JAR 和发行包 SHA-256 根据 Gradle 官方校验清单核对（https://gradle.org/release-checksums/）。原 Windows 私人目录、固定本地 JDK 和代理移出公共配置。首次联网下载需要可访问官方 Gradle/NeoForge 依赖服务。本地已有解包的 Gradle 8.10.2 可用：

```powershell
python tools/build_gate.py --gradle "D:\path\to\gradle-8.10.2\bin\gradle.bat" --offline --receipt build-receipt.json
```

示例路径需替换成实际位置，离线还需要原有完整依赖缓存；也可用本地 Gradle user properties 配置 JDK/代理，不提交机器私有路径。`--offline --gradle wrapper` 检查官方 URL 对应的完整缓存标记，缺失即 BLOCKED，不尝试偷偷下载。`--verify-only` 只验证现有 JAR 内容、版本和 hash，不证明本轮重编译。`--core-only` 不测试 host。

## 2. 只执行 CX0（可运行 JAR 前提）

准备已安装且本人已接受 EULA 的 NeoForge 1.21.1 专用服务器模板（libraries、eula.txt；不复制原存档和 mods）。优先与构建目标 21.1.200 一致，其他 21.1.x 版本需记录且单独验证兼容。输出目录必须不存在，且不得与模板互相嵌套。

```powershell
python tools/minimal_suite.py --template "D:\NeoForgeServer" --output "D:\SkyLynTests\AR2-08a-CX0" --scenario cx0
python tools/minimal_suite.py --template "D:\NeoForgeServer" --output "D:\SkyLynTests\AR2-08a-CX0" --scenario cx0 --execute-disposable-worlds
```

第一条仅显示计划，不启动服务端。第二条新建本地隔离世界、只复制必要运行库和指定 JAR，绑定 loopback。实际初始化用控制地形、默认关闭的研究入口；不运行既有存档。测试前铺设小平台、设置白天并关闭自然刷怪，用于排除干扰，不算普通生存场景。CX4 预置空箱及 donor 5木板（原场景初始化）；CX5 预置低矮树形资源、Actor 空手（这是受控树木资源夹具，不等同随机自然森林）。初始化后不指挥行动或注入物资。结束后通过独立 Minecraft console 检查目标方块，读取 Actor 的 SkyLynInventory，CX4 读取箱子 Items，记录原始回显。工具关联实际收据、任务验收、意图和依赖日志，并区分 BLOCKED、FAIL、INCOMPLETE、OBSERVED_MATCH_REVIEW_REQUIRED。最后一种仍需人工核对原生输出和初始条件，不能当完整 C2 PASS；CX5 必须人工核对真实采集和逐步合成。仅墙钟超时不能证明游戏 tick 目标失败。实际场景尚未运行；原生命令回显格式、场景合法性、地形可达及行为链仍需实测。

CX0 核验通过后再分别以新输出目录使用 `--scenario cx4` 与 `--scenario cx5`。`--scenario all` 按 CX0→CX4→CX5，遇首个非匹配结果停止。交付 `evidence.zip`、构建 receipt、必要时 build.log；不需要上传整个世界或游戏目录。之后才使用原 `playability_suite.py` 进行1/4/16 Actor 综合试验。原有快照、placement/task/dependency/intent/async/lifecycle 分析器保留。

## 3. 诊断

```powershell
python tools/portfolio_evidence.py path/to/server.log
```

输出明确的同修订移除关联与未关联事件；不能据其单独证明行为经济性。真实对照需同初始世界、Host/JAR、配置及观察窗口。
