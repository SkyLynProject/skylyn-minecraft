# AR4-14J 标准综合实机门（14I准备，尚未执行）

## Gate 0 — 进入实机的必要条件
当前 BLOCKED。不得把 14I 源码或旧 alpha.14 JAR 当已构建候选。
在已安装 JDK21、可取得 Gradle 8.10.2 和 NeoForge 21.1.200 依赖的环境中执行真实构建：
```
python tools/build_gate.py --gradle wrapper --receipt build-receipt.json
```
若依赖已缓存可加 --offline。真实 Git checkout 可另加 --require-clean-source；源 ZIP 不要求伪造 Git。
必须 host_build PASS、jar PASS、rebuilt true、inputs_before 与 inputs_after 一致，并记录实际 JAR hash。若 JAR 或源码变更，重新核对。完整构建不代表实机通过。

## Gate 1 — 固定16综合场景
- NeoForge 1.21.1，Java21；正常生存新世界，难度 normal，同一匹配 seed、原点、权限范围、模组及服务器配置。初始16 FULL Actor，空初始库存；不指定固定岗位比例。
- 仅初始合法授权；不逐动作下达指令，不补给资源来掩盖故障。为安全只在独立可丢弃世界测试。
- 初期诊断窗口约2802 ticks；长窗口24000 measured ticks（20 TPS下约20分钟）。使用实际 tick 而非墙钟代替。可重复同样16人实验，建议最终用3个匹配重复；不安排1/4/8规模差分。
- `playability_suite.py` 默认16，默认24000 ticks。示例（14J构建门通过后）：
```
python tools/playability_suite.py --template /path/to/accepted-neoforge-server --output /path/to/new-suite --actor-counts 16 --ticks 24000 --repeats 3
```
默认只预检；确认是隔离模板、接受 EULA 并确实准备实机后才加 `--execute-disposable-worlds`。模板必须已有独立服务端 libraries；测试工具不拷贝用户既有世界。不要使用 --use-built-jar 代替标准真实重建门。
- 结束后 `python tools/ar4_acceptance.py /path/to/new-suite`；保留 evidence.zip、原始 server.log、measurement.log、state.jsonl、manifest、summary、build receipt 和完整 JAR identity。EVIDENCE_READY 仅证据就绪，仍需要行为与效果复核。

## Gate 2 — 实际工作与协作复核
| 目标 | 需要的真实证据 |
|---|---|
| 1. 获取与加工木材 | 已确认方块移除、精确或独立确认的拾取、实际配方消耗/产出 |
| 2. 工作台 | 真实制作、合法放置并随后实际使用 |
| 3. 工具 | 制作、取得、装备及原生有效使用 |
| 4. 公共仓库 | 实际可用的共享仓储与双边库存变化 |
| 5. 跨成员供给 | 实际来源/目的地数量，独立 receipt，领取及归属 |
| 6. 跨工程依赖解除 | 实际依赖、交付与后继工作之间的关联 |
| 7. 并行工程 | 独立实际工作与效果，而非仅发出任务 |
| 8. 石材及石质工具 | 原生采集、配方消耗/产出及合法工具使用 |
| 9. 熔炉/照明 | 实际制作与放置，真实熔炉加工或灯具使用；记录环境机会 |
| 10. 进一步发展 | 已完成目标后形成合理新目标并执行 |
| 11. 树叶及障碍 | 真实局部处理及后继工作，未知不假定成功 |
| 12. 安全掉落物回收 | 实体及库存对账，不为回收突破权限/安全 |
| 13. 临时支援回收 | 已放置格、已清除格与材料证据，保留未知义务 |
| 14. 局部异常隔离 | 单成员阻塞/撤权或自然故障不无故取消其他合法任务 |
没有机会或证据不足的项目标记 NOT_OBSERVED / REVIEW_REQUIRED，不伪造通过或把它算作零产量。正常等待、休息、规避、合法探索不是无效活跃。

## Gate 3 — 安全、效率与退化
- 核对玩家/Host权限、保护范围、撤权后旧动作、重复实际效果与库存守恒、任务/资源所有权、历史义务；任何未解释的原生效果或控制冲突需要复核。
- 记录真实产出、工程闭环、资源协作、无效重复移动、重复生产、交接损失、阻塞/干预、任务闭环与原生 effects；对照同口径14前期资料。基线 AR4-12 的 ACTIVE_TASK 32.55%、NO_LOCAL_OFFER 46.50%、RECIPE_PENDING+SUPPORT_PENDING 18.25% 仅参考，研究方向60%/20%/10%不是硬通过阈值且不能代替产出。旧基线无完整 raw state/effect，不声称已证明同口径非退化。
- 保存 server tick 运行窗口、mod avg/max ms、队列等真实测量；Core 算法回归不等于 Host 性能。
- 最终以真实证据、人类复核及未解决差额判定。未完成任何阶段不得标记综合自治已通过。
