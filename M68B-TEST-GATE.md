# M68b 后续宿主测试准入（未执行）
1. Java 21 / NeoForge 21.1.200 完整构建；确认 mod 与 server_research 版本均为 alpha.68.1。
2. 在 disposable world 召唤同组 4/16 Actor；验证两处同类别仓已真实建成且观察新鲜、有空槽与足够库存差。记录无条件时不提出运输。
3. 审计同一 haul UUID：RELAY_RESERVED -> 源仓 STOCK_DELTA 负值 -> RELAY_PICKED -> 实际步行 -> 目的仓 STOCK_DELTA 正值 -> RELAY_DELIVERED -> MISSION_PROGRESS；取货阶段不得产生送达信用。
4. 比较真实箱槽、真实背包与每仓 store UUID，组内库存变化守恒（扣除其他独立已确认消费）。测试成员竞争、玩家开源/目标仓、目标箱毁坏、目标容量变化、饥饿/威胁抢占、路线失败与超时，必须释放租约；不重复送达、不凭空返还。
5. FULL/PRODUCTION/LOGISTICS 可调度；FOOD/EXPLORATION/GUARD 不可进行当前材料/矿物平衡。
6. 回归农业、熔炼、常规仓储、移动和战斗。对比 4/16 Actor 服务端 TPS/MSPT、mod hook 开销、运输成功率/等待与生产吞吐。未获得实测前不宣称性能改善。
