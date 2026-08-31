# ExecutionPlan（执行计划）

> Module：Core Domain Object（核心领域对象）
>
> Version：1.1
>
> Status：Design Stable
>
> Owner：Agent Runtime
>
> Created By：Planner
>
> Used By：Pipeline / Reflection / Runtime

---

# 一、模块定位（Module Position）

ExecutionPlan（执行计划）是 Agent Runtime 中的核心领域对象。

它不是 Planner 的私有对象，而是整个 Runtime 执行流程中的核心数据模型。

它负责描述一次 Agent 任务：

- 要完成什么目标
- 需要经过哪些执行步骤
- 当前执行状态
- 当前执行进度

整体流程：

```
User Request → Planner → ExecutionPlan → Pipeline → PlanStep Execute → Reflection → Response
```

---

# 二、为什么需要 ExecutionPlan（Why）

如果没有 ExecutionPlan，Runtime 收到用户请求后只能直接执行：

```
User: 分析机房异常
Runtime: ???
```

Runtime 不知道任务目标是什么、是否需要多个步骤、当前执行到哪里、失败后如何恢复。

因此需要一个中间对象，将用户意图转换为可执行计划。

ExecutionPlan 就是 Runtime 可以理解的执行说明书（Execution Specification）。

---

# 三、核心定位（Core Concept）

ExecutionPlan 可以理解为：一次 Agent 任务的执行蓝图，类似建筑设计中的施工图。

施工图描述建造目标、建造步骤、施工顺序，但不会自己施工。

同理：

- ExecutionPlan 负责描述任务。
- Pipeline 负责执行任务。

---

# 四、职责（Responsibilities）

## 1. 描述任务目标（Goal）

例如：`分析昨天 CPU 异常服务器`。

## 2. 描述执行结构（Execution Structure）

ExecutionPlan 包含多个 PlanStep：

```
Step1: 获取服务器数据
Step2: 分析异常原因
Step3: 生成分析报告
```

## 3. 保存执行状态（Execution Status）

记录当前计划状态（PlanStatus 枚举）。

## 4. 保存执行进度（Execution Progress）

记录当前执行到哪一步（currentStep），用于 Pipeline 调度、任务恢复、状态展示。

---

# 五、不负责什么（Non-Responsibilities）

1. 不负责任务执行（不执行 Tool / LLM / Memory）。
2. 不负责具体执行方式（描述"分析服务器异常"，不描述"调用 CpuAnalyzeTool"）。
3. 不负责生命周期管理（Session / Conversation / User 生命周期属于 Runtime Lifecycle）。

---

# 六、核心结构（Structure）

## V1（与代码一致，`planner/model/ExecutionPlan.java`）

```
ExecutionPlan
├── planId
├── name
├── goal
├── steps          List<PlanStep>
├── status         PlanStatus
├── currentStep    Integer（当前执行步骤索引）
├── result         Object（最终执行结果）
├── createTime
└── updateTime
```

---

# 七、字段说明（Fields）

| 字段 | 类型 | 说明 |
|-|-|-|
| planId | String | 计划唯一 ID |
| name | String | 计划名称 |
| goal | String | 任务目标 |
| steps | List\<PlanStep\> | 执行步骤 |
| status | PlanStatus | 当前计划状态 |
| currentStep | Integer | 当前执行步骤索引 |
| result | Object | 最终执行结果 |
| createTime | DateTime | 创建时间 |
| updateTime | DateTime | 更新时间 |

### 为什么没有 ToolList？

ExecutionPlan 不保存 Tool 列表。Tool 属于执行阶段，ExecutionPlan 只负责描述做什么（What），不描述用什么做（How）。Tool 的选择由 Pipeline 在执行阶段通过 ToolRegistry 决定（AP-016）。

### 为什么没有 Result？

ExecutionPlan 不负责保存最终业务结果。执行结果（如查询到的服务器数据、生成的报告）属于 AgentContext.RuntimeData。ExecutionPlan 只负责计划，不是执行记录。

---

# 八、PlanStep（执行步骤）

PlanStep 是 ExecutionPlan 内部最小执行单元。

它描述：当前步骤需要完成什么，以及如何获取输入、如何保存输出。

## 结构（V1.1，与代码一致）

```
PlanStep
├── stepId
├── name
├── description
├── action             能力标识（对应 ToolRegistry 中的能力）
├── inputMapping       数据契约（Map<参数名, RuntimeData JsonPath>）
├── outputKey          结果存储键（存入 RuntimeData 的键）
├── status
├── result
└── errorMessage
```

## 字段说明

| 字段 | 类型 | 必填 | 说明 |
|-|-|-|-|
| stepId | String | 是 | 步骤唯一 ID |
| name | String | 是 | 步骤简短名称 |
| description | String | 是 | 步骤详细任务描述（供 LLM 或人阅读） |
| action | String | 是 | 能力标识，如 `QUERY_METRIC`。Pipeline 将用此去 ToolRegistry 查找具体工具 |
| inputMapping | Map\<String, String\> | 否 | 数据契约，键为 Tool 入参名，值为 RuntimeData 中的 JsonPath（如 `$.cpuResult`） |
| outputKey | String | 是 | 结果存储键，Tool 执行后的结果将存入 AgentContext.RuntimeData 的此键名下 |
| status | PlanStepStatus | 是 | PENDING / RUNNING / SUCCESS / FAILED / SKIPPED |
| result | Object | 否 | 当前 Step 执行结果，下一步执行可能依赖 |
| errorMessage | String | 否 | 失败时的错误信息 |

### V1 为什么没有 previousStep / nextStep？

当前执行流程是线性的，`List<PlanStep>` 天然具备顺序关系，因此 previousStep / nextStep 暂不需要。未来 Workflow 支持分支、并行、循环时再升级。

---

# 九、ExecutionPlan 生命周期（Lifecycle）

完整生命周期（对应 PlanStatus 枚举）：

```
CREATED
↓
RUNNING
↓
STEP_EXECUTING
↓
REFLECTION（V2，V1 不进入）
↓
FINISHED / FAILED
```

具体流程：

## 1. 创建阶段

Planner 根据用户请求生成 ExecutionPlan，状态为 `CREATED`。

## 2. 执行阶段

Pipeline 按 PlanStep 执行，并不断更新 currentStep、status、result。

## 3. 反思阶段（V2）

Reflection 根据 ExecutionPlan 与执行结果判断是否完成、是否需要补充步骤。

## 4. 完成阶段

Runtime 输出 Final Response，计划结束。

---

# 十、ExecutionPlan 与 AgentContext 的关系

AgentContext 是一次 Agent 执行的总上下文，ExecutionPlan 是其核心组成部分之一（V1 直接挂在 AgentContext 上）：

```
AgentContext
├── executionPlan
├── runtimeData
├── executionHistory
├── state
└── metadata 字段（conversationId / userId / traceId / source）
```

- ExecutionPlan 负责任务定义。
- AgentContext 负责整个运行过程的数据管理。

---

# 十一、ExecutionPlan 与 ExecutionState

概念上二者分离：

- ExecutionPlan 负责：我要完成什么（Step1 / Step2 / Step3）。
- ExecutionState 负责：现在执行到哪里（Step2 running）。

关系：

```
ExecutionPlan + ExecutionState → 一次完整执行实例
```

## V1 设计选择

V1 阶段 ExecutionPlan 与 ExecutionState 暂不完全拆分（状态字段 status / currentStep 内嵌于 ExecutionPlan），以降低复杂度。

未来可演进为：ExecutionPlan（静态计划）+ ExecutionState（动态状态）。

---

# 十二、架构原则（Architecture Principles）

- **AP-027：创建者不等于拥有者** — Planner 创建 ExecutionPlan，但 ExecutionPlan 属于 Runtime。
- **AP-010：ExecutionPlan 是执行核心对象** — 它贯穿整个执行生命周期。
- **AP-009：Planner 负责 What，Runtime 负责 How** — Planner 决定做什么，Runtime 决定怎么做。
- **AP-005：Plan 与 State 概念分离** — 概念上分离（静态计划 vs 动态状态），V1 允许合并实现。

---

# 十三、未来演进方向（Evolution）

## Version 1

线性执行：`Step1 → Step2 → Step3`

## Version 2

条件执行：`Step1 → Condition → Step2`

## Version 3

复杂工作流，支持并行、分支、循环：

```
   Step2
Step1
   Step3
```

---

# 十四、总结（Summary）

ExecutionPlan 是 Mini Agent Runtime 的核心领域对象，它连接 Planner → Pipeline → Execution → Reflection。

它定义：Agent 要完成什么任务、任务包含哪些步骤、当前执行状态。

核心思想：

> ExecutionPlan 描述任务，而不是执行任务。
> Planner 创建它，Runtime 管理它，Pipeline 执行它。

---

# 相关架构原则

- AP-010: ExecutionPlan 是执行核心对象
- AP-016: ExecutionPlan 不绑定 Tool
- AP-027: Creator 与 Owner 分离
- AP-005: Plan 与 State 概念分离
