# AR4-12abcd 现场验收（未执行）
1. 备份世界，使用 JDK21 在完整仓库执行 python tools/build_gate.py --gradle wrapper --require-clean-source。检查唯一候选 JAR，/skylyn version 为 AR4-12abcd / 0.4.0-alpha.13。完整 host 类型编译及 Jar 验证必须成功后才能测试。
2. 匹配 AR4-10、AR4-11abcd 的 fresh world 种子、spawn 坐标、难度、授权半径、mobGriefing、时长、同硬件；至少分别三次16人 /skylyn spawn_survival 16 full 24。第一轮以原日志 ~3010 world ticks 为对照，再延长到 24000 ticks。不要用旧存档当作同条件新局。
3. 服务端启用 JVM -Dskylyn.research.snapshot=true（现有 research runner 已设置），保留 debug.log、原生状态/效果边界、构建凭证及性能窗口；对照有/无研究日志的额外采样开销。
4. A：平坦森林、初始五格十字周围有岩壁、断裂地形、有本地既有设施、禁止破坏区域、无安全站点反例。检查 base footprint -> site -> org task -> mission -> native production -> physical placement/registration 各自时间和身份。无法找到合法点要报告条件，不能以穿越/强制布置替代。
5. B：观察同一 Actor 的实际原木->木板->工作台库存扣增、放置扣1、工作台注册后实际工具原生制作；检查配方无站点、物资不足、不同木种、突然撤销、配方重载、原生事件拒绝、设施掉失。验证共享工具实放/实取及个人库存，模拟状态不算。
6. C：多员工对相邻失败 waypoint 的共享退避、有效资源发现/合法定向交通保留；纯探索委托应仍允许充分探索。观察无进展移动、阻塞原因、未结束任务、空闲率。任务数降低本身并不是效率。
7. D：在相同时间窗运行 python tools/ar4_production_audit.py debug.log，同时使用现有 playability_suite / ar4_acceptance。比较首次合法工作台注册、首次实际工具入库/装备、首次公共存储、真实物品净增/扣减、首次工程地形能力、完成任务耗时、未结束/阻塞任务和真实16人性能窗口。若原始快照缺失、实际人数变化、源/JAR不一致或保护语义异常，不能给出通过结论。保留 AR4-11abcd 的地形、救援、矿道、保护和撤销测试。
8. 失败日志优先检查 COMMISSIONING_BLOCKED condition=base_footprint/table_site、L0_ROOT_RESULT goal=FACILITY:table、L0_QUERY_RESULT 的 complete/statuses、ORG_TASK_CREATED/ATTACHED、L3_PLAN_SELECTED、NATIVE_CRAFT_OBSERVED、FACILITY_SHARED、MISSION_PROGRESS、TASK_BLOCKED 及实际效果快照。报告不能代替原生证据。
