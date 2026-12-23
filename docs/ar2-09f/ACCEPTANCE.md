# 本地验收

完整构建优先：
`python tools/build_gate.py --gradle wrapper --receipt build-receipt.json`
再运行原 minimal_suite.py（CX0/CX4/CX5），参见docs/ar2-08a。真实通过后，在各版本自己的完整仓库中，使用同一个合法专用服务器模板、新输出目录和相同参数：
`python tools/playability_suite.py --template "D:/NeoForgeServer" --output "D:/SkyLynTests/09f" --actor-counts 4,16 --ticks 24000 --seed 7142026 --repeats 2 --execute-disposable-worlds`
基线使用不同新输出目录，不覆盖现有世界或伪造物资。版本分别使用各自构建门禁、JAR和证据工具。可以先去掉execute选项查看计划。对每个同规模同重复序号的playability.json：
`python tools/purpose_regression.py --baseline <old-playability.json> --candidate <new-playability.json>`
历史诊断另行使用 `python tools/purpose_regression.py --historical-log debug.log`。
真实验证要求：逐步证实空手原木、木板、工作台真实获得及放置、木/石镐、合法矿物取得、熔炼、完整短树采集、再种植、战斗及恢复、仓储/房屋、铁桶及农业。观察真实有效产出、实际消耗、失败、空闲、移动和主线程成本；拒绝只因SCOUT比例下降就认定改善。若无真实机会，标注缺测/未观察，不强判失败或成功。所有真实场景仍UNTESTED。09f不是正式冻结。
