# M62 / AR4-14C：L3 动作授权与林业工程闭环

## 本轮目标

把 AR4-14B 的 L3 局部计划接入真实动作边界：L3 产生动作意图，控制平面验证当前工程和计划，L4 只能执行短期、一次性的动作许可，并通过观察到的效果回写工程产出。

## 已完成

### 1. `ProjectAction` 与 `ProjectActionPermit`

新增：

- `ProjectAction`：记录动作所属计划、工程、Worker、generation、阶段、目标、工具、材料和数量；
- `ProjectActionPermit`：由控制平面签发的短期一次性 L4 许可；
- 许可必须匹配当前 L3 计划，且动作类型必须在计划的 `allowedActions` 中；
- 阶段切换、Worker 释放、工程阻塞或重新提交计划时，旧许可会失效；
- 许可只能消费一次，重复提交会被拒绝。

### 2. L3 计划声明允许动作

`ProjectPlan` 新增 `allowedActions`：

- L3 负责声明本地计划允许的动作类型；
- L2 不替 L3 选择具体动作；
- AR4-14B 的旧构造方式保留兼容入口，但新计划应显式声明动作集合。

### 3. L4 效果回写

`ProjectControlPlane` 新增：

- `authorizeAction(...)`：验证并签发 L4 许可；
- `completeAction(...)`：消费许可并回写观察到的工程效果；
- 没有产出数量的动作（捡落物、回收垫脚、入库）也会作为去重的真实效果记录，不再要求伪造资源产出。

### 4. `ForestryProject` 阶段执行器

新增林业 L3 阶段规划：

```text
HARVEST -> CLEAR_LEAVES -> COLLECT_DROPS -> RECLAIM_SUPPORT -> STORE -> VERIFY
```

执行器根据 `ForestryObservation` 自主选择：

- 砍伐树干；
- 清理叶子；
- 拾取地面掉落物；
- 回收临时垫脚方块；
- 将木材放入工程仓库。

它只生成计划和动作意图，不直接修改世界状态。实际效果必须通过 `ProjectActionPermit` 回写。

## 验证结果

- Java 核心与测试共 138 个文件通过 JDK 内嵌编译器编译；
- 全部 58 个 core smoke 程序通过；
- 新增 `ForestryProjectSmoke`，覆盖动作越界防护、许可单次消费、砍伐、清叶、捡落物、回收垫脚、入库、验收的完整链路。

## 当前仍未接入

- NeoForge 宿主尚未把 Minecraft 世界事件接入 `completeAction(...)`；
- 真实方块坐标、实体掉落物、工具耐久和库存槽位尚未由宿主适配器提供；
- `ProjectDirective` 仍未写入 `ProjectStore` checkpoint；
- 当前仍未进行 NeoForge 宿主构建和实机验收。

## 下一步：AR4-14D

1. 编写 NeoForge 宿主适配器，把方块破坏、掉落物拾取和库存变化转换成 `ProjectAction` 效果；
2. 将 `ForestryObservation` 替换为真实世界观测；
3. 对工具、垫脚方块和掉落物加入坐标级债务核验；
4. 在实机中验证一人林业工程不会中途换树、遗留垫脚或因叶子遮挡发呆。
