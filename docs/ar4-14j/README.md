# AR4-14J — 16 Actor综合实机候选（源码交付）

输入：AR4-14I `4310fa6bca2575a4aefef34e4b02086c96624a47df2aae7db020b2d23acd843e`；累计补丁基线原始 `skylyn-minecraft-m62.zip` `7a5bee4a9ec118fbc77eefa9b09135a7a5191524a6e01eb3eff86b85be5dc022`（AR4-14C）。主设计仓库 `0a44fc14dfa63895e2c2a3e9413716a9b8d2d416`，继承 v2.0 + DR-002 0.2 固定采用，主仓库未改动；源清单漂移未修复。没有远端提交、共享发布或虚构 Git 历史。

本轮增量：
- 统一候选标识 AR4-14J / 0.4.0-alpha.16，NeoForge 1.21.1/21.1.200，保留历史 Forge 后端不变。
- 新 `SKYLYN_FIELD_START` 在实际 spawnSurvival 入口记录版本、请求人数、profile、工作半径、起点、维度、服务器 tick 和 research snapshot 标志；实际注册及出生结果须独立检查。手动日志观察工具 `ar4_14j_observe.py` 核对16 FULL 注册、连续状态/性能样本、实际效果及既有集成审计。它不伪造自动化测试的 clean exit 或通过结果。
- 修复 Java argfile 路径引用（便于包含空格的本地目录）；构建输入指纹增加 core/build.gradle；JAR 门明确拒绝旧 ProjectActionPermit.class。真实 Windows 构建未执行。
- 资源回收未取得实际 pickup handle 时不宣告已开始；继续已支付热加工时重新核验炉子权限。保留所有原生安全检查。
- 累计补丁包含14D–J所有相对原始快照的文件变化和删除清单。支持已知中间版本的安全预检；未知本地更改拒绝自动覆盖。
- 已有 14I 项目容量、原生效果结算、战略保留、L0 注册等实现不扩大；完整权责迁移、磁盘工程恢复、通用资源池、复杂树木/水域/深矿、全部迟到回执、实际性能仍有差额。
- 本次本地交付路径由用户明确决定；只有其真实本地编译通过后才进入16人实机。不能宣称已达到综合自治/非退化标准。

验证：
- `javac 21.0.12.1`；369 Core 文件编译成功，175/175 Java smoke PASS。
- Python 149/149 PASS（启动期无关 spreadsheet warmup 警告，测试退出0）。
- NeoForge 43文件语法解析 PASS，未进行 SDK 符号/类型编译。
- 实际离线构建门退出2：Gradle wrapper distribution not cached。未生成 JAR、未运行 Minecraft、未得到实机数据。
- 完整实际结果见 VALIDATION.txt、BUILD-RECEIPT.json；本地步骤见 LOCAL-FIELD-GUIDE.md。标准综合固定16，不安排1/4/8差分。
