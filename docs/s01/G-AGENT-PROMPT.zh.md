# S01-G 本地 Agent 执行指引

继续按照主仓与领域 AGENTS.md、docs/s01/PLAN.zh.md 和 F-AGENT-PROMPT.zh.md 执行；本文件覆盖旧版种子、出生点、复活、测量及证据口径。

1. 先保存 F 原始源码差异、构建回执、JAR哈希、原始失败日志和 evidence/bundles/s01f-field.zip；不得将旧失败改为通过。解压累计补丁，`python apply_patch.py "<领域仓库>"` 预检，再 `--apply`。未知本地修改三方核对后保留，禁止强制覆盖。目标 S01-G / 0.4.0-alpha.23。
2. 实际 NeoForge 构建：`python tools/build_gate.py --gradle wrapper --receipt "<归档目录>/build-receipt.json"`；保存编译输出。若真实 API 不兼容，仅做必要兼容修复并记录，不能偷偷改变行为。
3. 使用独立 NeoForge 模板及未存在的输出目录。固定 seed 19970823、真实世界玩家默认出生点、16 FULL、radius24、24000 measured ticks、空初始库存、正常生存。不要加 --x/--z（默认查询真实出生点）。例如：
```
python tools/playability_suite.py --template "<独立NeoForge模板>" --output "<新归档目录>/suite" --actor-counts 16 --seed 19970823 --ticks 24000 --repeats 1 --port 25576
```
先预检，确认目录/端口/Java后使用同一命令加 `--execute-disposable-worlds`。确保实际记录 origin_mode=world_spawn、world_spawn/实际 spawn marker、固定 seed、16真实身份。直接使用 server_research.py 时显式 `--world-spawn`；独立新世界 server.properties 固定 level-seed=19970823。严禁选择 (0,0) 或另找矿源多的出生点代替固定场景。若默认出生区域不符合维护者确认的海边场景，记录坐标和 Host/世界生成配置差异，不自行更换种子。
4. 完成实际生成后的24000 measured ticks，而不是服务端 uptime 24000；启动/其他生成组/关闭不计入。保留所有失败试验。正常死亡允许复活，但 ACTOR_DEATH、SKYLYN_RESPAWN 需分别记录原因、生命/饥饿、出生点、库存/装备一致、旧授权回收和新 generation；禁止把复活或最后存活16人写成无死亡。重点检查饥饿长期为0时最低2HP、非饥饿伤害仍可致死、实际食物使健康恢复、实际死后复活不掉物且不复制。未触发死亡或回血写 UNTESTED，不强制在标准组人为伤害/喂食。特殊复活失败保留证据，必要时单独合法宿主测试。
5. 观察自行开矿：海边首先核对实际入口、方向、承重、邻接水/落沙、实际地下通道保护、施工和回程，不允许直接寻找隐藏矿源或人工预挖。`MINE_CONDITION_BLOCKED` 新字段与真实 site、project、actor 关联。`IDLE_SCOPE_DETAIL` 核对无使命 Actor 实际候选和可用目标；查明未采用的具体门槛。检查 S01-F 原有木材、仓储、探索及有效任务是否保持，物流是否真正服务于生产，不把重复转移算增长。
6. 归档完整 server.log、measurement.log、state.jsonl、suite/build/JAR/manifest、原始 debug.log。用工具 `s01_field_review.py` 分析单一 FIELD_START 运行；旧F日志有多个起点，保留原档，明确切出对应完整运行后再分析，不把切片冒充原档。工作时间按差值和复活重置分段，缺测未知。保持 S01 原五项及稳定判据；食物供给按真实机会评价，不要求凭空满足。生成 REPORT.zh.md / FINDINGS.json / MANIFEST.json / SHA256SUMS.txt 和可分享证据包。分别标记进化/保持/退化/证据不足。旧F与G地图不同，只能作非受控历史对照；固定种子后才可做同条件版本差分。不要修改策略后将结果混入同一次试验。
