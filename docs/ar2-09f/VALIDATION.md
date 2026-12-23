# 实际验证
- 输入ZIP SHA256 7f96eac71bfbe0da548559aa431f3f84f9954cfabec02f2d80068b7f17a33766；父提交 0c6e01f03c928dd71573e4b6dcc892f1412713c8；设计ZIP SHA256 468b39ac60189ab4afbde9315bda5d4f6dcabc5a297d3c327706a009e45acf32。
- javac --release 17 编译全部核心和测试源码通过；142/142独立java -ea测试通过。ActionEconomySmoke新增几何接近与重复拒绝、有限等待、资源类型采样、测试配方链实际库存差分契约。
- Python unittest 113/113通过；新3项人工数据比较/缺测/历史去重测试。首次历史解析测试失败（正则多余转义），已修正并重跑全部测试。无关spreadsheet warmup warning不影响unittest。
- Parsed 343 Java sources; syntax errors=0。不是完整NeoForge类型编译。
- 独立版本检查通过，原离线Wrapper前置检查BLOCKED：发行包缓存缺失。无新JAR，C2/E1/E2 UNTESTED。
- 历史08i debug.log实际读取，347/362 SCOUT，95资源接近、3设施接近、249其他SCOUT；结果仅历史报告标签，不是匹配版本对照。
- 当前实际游戏产出、计算成本、注意力缓解均未验证。无远程推送。
