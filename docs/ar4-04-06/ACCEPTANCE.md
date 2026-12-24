# AR4-04～06 宿主验收（均UNTESTED）
使用JDK21及实际NeoForge依赖完成完整构建：
```
python tools/build_gate.py --gradle wrapper --require-clean-source --receipt D:/SkyLynTests/AR4-06-build.json
python tools/minimal_suite.py --template "D:/NeoForgeServer" --output "D:/SkyLynTests/AR4-06-minimal" --scenario all
python tools/playability_suite.py --template "D:/NeoForgeServer" --output "D:/SkyLynTests/AR4-06-N1" --actor-counts 1 --require-clean-source --ticks 24000 --seed 7142026 --repeats 2
```
后两条先预检，核对隔离世界后加--execute-disposable-worlds执行。实际路径按本机修改。然后测试4、16并同条件重放AR4-03、AR3-07def。单轮观测不足以证明非劣效。
```
python tools/ar4_collective_audit.py debug.log
```
保留原生证据、实际库存、任务与日志。重点场景：
| 场景 | 实际验收 |
|---|---|
| C01 | 有合法可达的泥土/草地和天然叶片时，当前矿道格真实移除；无矿物虚假入账 |
| C02 | 未知、玩家建筑、农田、道路、人员占位、支撑、撤权、液体/落沙、原生取消，均不可越过保护 |
| C03 | 上部实际空气后继续清掉当前列足部；原来已踩过的天然地表可有意开挖，但不能破坏实际道路 |
| B01 | 平坦可观察环境选取一套旋转模板，真实工作台、熔炉、箱位及相邻操作面有序且不冲突 |
| B02 | 地形不适配或旧设施与标准布局不兼容，保留原自适应方案、不拆旧设施、不阻断工作台 |
| M01 | 实际三段下降矿道净空及支撑，Actor原生下行、工作并实际原路返回；几何USABLE不是通过此项 |
| M02 | 当前退路发生阻塞、支撑或光照变化时，不继续深入；不虚构维修完成 |
| M03 | 单矿面服务站不聚集多名重复调查者；现场阻塞时其他成员工作不受影响 |
| R01 | 原伐木清障、拾取、生产、工具共享、地图记忆、原生权限和收益验收不退化 |

完整仓库外壳/住宅、任意障碍、自动支撑修补及壁挂火把是后续明确缺口，不能把上述有限试验当作这些功能已完成。
