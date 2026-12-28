# SkyLyn Minecraft — NeoForge 1.21.1 测试环境

本目录记录如何在本机把 `neoforge-1.21.1` 子工程编译并跑起来。原始 M3 压缩包里的
host 部分标注为「未编译、未验证（DNS 不可用）」，这里给出了可复现的构建环境。

## 环境前提（本机实测路径）

- JDK 21：`C:/Users/haojun0823/.jdks/jdk-21.0.2`（NeoForge 1.21.1 要求 Java 21）
- Gradle 8.10.2 发行版：`C:/Users/haojun0823/.gradle-local/gradle-8.10.2`（wrapper 已指向本地 zip）
- 上游系统代理：`127.0.0.1:7890`
- 本地转发桥：`tools/proxy_bridge.py`，监听 `127.0.0.1:17890`

换机器时改这三处即可：
1. `neoforge-1.21.1/gradle.properties` 里的 `org.gradle.java.installations.paths`
2. `neoforge-1.21.1/gradle/wrapper/gradle-wrapper.properties` 里的 `distributionUrl`
   （可改回官方 `https://services.gradle.org/distributions/gradle-8.10.2-bin.zip`）
3. `gradle.properties` 里的代理端口（或删除代理配置，若网络可直接访问各仓库）

## 为什么需要转发桥

本机的 HTTP 代理会拦截 `CONNECT maven.neoforged.net:443`（TLS 握手被中断），
但放行该域名 CDN 的 IP。`proxy_bridge.py` 只把 CONNECT 的目标 IP 改写为 CDN IP，
TLS 的 SNI / Host 仍保留原域名，因此 CDN 能正确路由。Gradle 通过
`systemProp.https.proxyHost=127.0.0.1` + `proxyPort=17890` 走这个桥。

CDN IP 会变化。若构建报握手失败，用 DoH 重新解析取一个新 IP：

```
curl -x http://127.0.0.1:7890 -H "accept: application/dns-json" \
  "https://cloudflare-dns.com/dns-query?name=maven.neoforged.net&type=A"
```

把得到的 A 记录 IP 传给桥的 `--rewrite-ip` 参数后重启桥。

## 构建 / 运行步骤

1. 启动转发桥（保持运行）：

   ```
   python tools/proxy_bridge.py --listen-port 17890 --upstream-port 7890 \
       --rewrite-host maven.neoforged.net --rewrite-ip 95.173.204.16
   ```

2. 编译：

   ```
   cd neoforge-1.21.1
   JAVA_HOME=C:/Users/haojun0823/.jdks/jdk-21.0.2 ./gradlew build --no-daemon
   ```

   产物：`neoforge-1.21.1/build/libs/*.jar`

3. 启动测试客户端（首次会下载 Minecraft 1.21.1 与资源，较慢）：

   ```
   JAVA_HOME=C:/Users/haojun0823/.jdks/jdk-21.0.2 ./gradlew runClient --no-daemon
   ```

## 游戏内测试步骤

在冒险模式/创造模式的**平坦超平坦世界**（同高、已加载地形）里执行：

```
/summon skylyn_minecraft:actor ~2 ~ ~
/skylyn move @e[type=skylyn_minecraft:actor,limit=1,sort=nearest] ~8 ~ ~
/skylyn stop @e[type=skylyn_minecraft:actor,limit=1,sort=nearest]
```

- `move` 要求操作者权限 ≥ 2、目标为已加载方块、与目标同高、距离 ≤ 32 格。
- 移动由原生 `MoveControl` 驱动，不是传送；到达判定用方块坐标。
- 这是实验性 host：无任务持久化、无避障寻路、无玩家所有权、无反馈显示。
- 实体临时使用原版僵尸贴图，但它是独立实体，不是僵尸也不是玩家。

## 已知状态

- core（Java 17）三套 smoke 测试：已通过（见 `docs/archive/milestones/TEST-RESULT.txt`）。
- host（NeoForge 1.21.1）：见 `docs/archive/milestones/TEST-RESULT-1.21.1.txt` 的最新构建/运行结果。
- 未做 SkyLyn v1.0 一致性声明；mod 版本 `0.1.0-alpha.3`。
