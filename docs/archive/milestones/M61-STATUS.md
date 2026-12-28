# M61 / AR4-14B：L2 工程协调与 L3 局部计划

## 本轮目标

在 M60 的持久 `Project` 之上，建立 L2/L3 的责任边界：L2 负责工程级协调，L3 负责工程内部计划，L4 仍然只执行真实动作。

## 已完成

### 1. `ProjectControlPlane`

新增 `core/src/main/java/skylyn/minecraft/core/ProjectControlPlane.java`：

- L2 创建、启动、恢复和验收工程；
- L2 分配和释放 Worker Lease；
- L2 接收工程级进度、阶段、阻塞和支援事件；
- L2 不创建 L3 的路线、工具、材料或动作序列；
- L3 只能在当前工程、阶段和 generation 下提交局部计划；
- Actor 不能同时持有不同工程的局部计划；
- 工程阶段变化会提升 generation，使旧 L3 计划失效。

### 2. 显式 `ProjectDirective`

新增 `ProjectDirective`，用于记录 L2 的显式约束：

- 目标区域；
- 路线要求；
- 工具要求；
- 材料要求；
- 工程约束；
- 优先级；
- 暂停、恢复或取消。

Directive 是约束，不是 L2 逐步编写的动作脚本。L3 读取有效约束后，自主形成局部计划。

### 3. L3 `ProjectPlan`

新增 `ProjectPlan`，明确记录 L3 自主选择的：

- 当前阶段；
- 局部目标；
- 工具；
- 垫脚或建造材料；
- 路线；
- 局部约束。

控制平面只验证计划是否属于当前工程、当前阶段和当前 Worker Lease，不替 L3 选择这些内容。

### 4. 工程级 `ProjectEvent`

新增工程级事件流：

```text
PROJECT_CREATED
PROJECT_STARTED
WORKER_BOUND
PLAN_SUBMITTED
DIRECTIVE_ISSUED
PROGRESS
PHASE_CHANGED
BLOCKED
SUPPORT_REQUESTED
VERIFYING
COMPLETED
```

这些事件用于上游报告和 L2 诊断，不再要求上游从大量 L4 动作日志推断工程是否有进展。

## 设计上的进化

- L2 从“选择 Actor 下一步动作”进化为“协调持久工程”；
- L3 从“不断提交候选动作”进化为“持有工程内部局部计划”；
- 路线、工具和垫脚材料选择从 L2 下沉到 L3；
- 阶段改变会使旧局部计划失效，但不会丢失工程产出；
- 阻塞和支援请求成为工程事件，而不是任务静默消失；
- 上游可以直接统计工程进度、阶段和异常。

## 当前仍未接入

- NeoForge 宿主尚未将现有运行中的 Mission 自动映射到 `ProjectControlPlane`；
- L4 尚未从 `ProjectPlan` 读取工具、材料和路线；
- 尚未实现林业工程的真实树木、叶子、掉落物和垫脚动作；
- Directive 尚未写入 `ProjectStore` checkpoint；
- 当前仍未进行 NeoForge 宿主构建和实机验收。

## 验证结果

- Java 核心与测试共 133 个文件通过 JDK 内嵌编译器编译；
- 全部 57 个 core smoke 程序通过；
- 新增 `ProjectCoordinationSmoke`，覆盖 L2 工程边界、L3 局部计划、显式 Directive、阻塞恢复、阶段切换和事件流。

## 下一步：AR4-14C

1. 将 L3 计划接入真实动作授权；
2. 让 L4 只能执行当前 L3 计划允许的动作；
3. 先实现 `ForestryProject` 的阶段执行器；
4. 验证一人完成“砍伐—清叶—掉落回收—垫脚回收—入库”的完整工程；
5. 之后再接入运输工程和四人协作。
