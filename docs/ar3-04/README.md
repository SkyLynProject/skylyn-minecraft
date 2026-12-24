# AR3-04 — L2 组织资产事实与持久化共享

运行版本 `0.3.0-alpha.4`；交互契约 `0.2.0`。父版本 AR3-03。
扩展原 OrganizationKnowledge 与 OrganizationArchive，维护全部当前成员的实际持有、装备、耐久、物品组件、能力及工作事实。保留原仓库资源账本、实际库存及任务所有者。信息不是物资、预约或执行授权。
核心/工具回归PASS；宿主完整构建BLOCKED；实际NBT兼容、服务器重启、共享协作及性能UNTESTED。没有新运行JAR。
**升级前备份世界存档，特别是 skylyn-organization.bin。** 新版可读取旧schema 1，但旧版不能读取新版schema 2。回退时使用相应的旧备份，不要删除或覆盖真实实体库存。
