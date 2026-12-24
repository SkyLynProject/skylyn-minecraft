# AR3-00 验证记录

- 输入 `skylyn-minecraft-ar2-09f.zip` SHA256 `fa080b3be9221f4e959142781b01370d985034eafeb925052bae9df624617be2`；父提交 `104df83367738907a82caf7fe10543183c2123cb`。
- 完整核心及测试源码以javac --release 17实际编译成功；142个独立java -ea测试程序全部通过。Java产品源码无变更。
- Python全量117/117通过（新增4项：历史缺测、顺序/真实库存差、身份/顺序隔离、Git清洁身份）。无关spreadsheet warmup警告未影响实际测试。
- 单Actor两次重复的只读预检实际通过（临时模拟模板目录，非真实运行库）；未新建输出、未启动服务器。
- 新工具实际分析09f历史日志，结果见historical-09f.json。
- 当前没有Gradle安装，离线发行包缓存缺失；完整NeoForge类型编译、JAR、C2/E1/E2均未执行。前置检查见最终交付凭证说明。无新游戏功能、无强度改善声明。
- 实际Skill查询成功6项；历史源码树及跨项目报告核对见baseline-catalog.json。无远程推送。
