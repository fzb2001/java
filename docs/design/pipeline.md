# Pipeline（执行流水线）

> Module: Agent Runtime Core
>
> Version: 1.1
>
> Status: Design Stable
>
> Role: Execution Orchestrator（执行编排器）

---

# 一、模块定位（Position）

Pipeline 是 Agent Runtime 中负责执行 ExecutionPlan 的核心模块。

它连接：

```
Planner → ExecutionPlan → Execution → Tool / LLM / Memory
```

整体流程：

```
User Request
↓
Planner
↓
ExecutionPlan
↓
Pipeline
↓
PlanStep
↓
Action
↓
Tool
↓
Result
```

Pipeline 的核心职责：按照 ExecutionPlan 描述的步骤，驱动任务执行。

---

# 二、为什么需要 Pipeline

如果没有 Pipeline，Runtime 需要直接处理：

- Step 执行
- Tool 调用
- 状态更新
- 异常处理

最终 Runtime 会变成：

```
Runtime
├── Planner
├── Tool
├── LLM
├── Database
└── Business Logic
```

造成：高耦合、难扩展、难维护。

因此增加 Pipeline：

```
Runtime        → 负责生命周期
↓
Pipeline       → 负责执行流程
↓
Node / Action  → 负责具体能力
```

---

# 三、核心职责（Responsibilities）

## 1. 接收 ExecutionPlan

Pipeline 输入是 ExecutionPlan，不是 UserMessage / Prompt。

Pipeline 不负责理解用户意图。

## 2. 按 PlanStep 执行任务

```
Step1 → Step2 → Step3
```

Pipeline 负责：获取当前 Step → 执行 → 进入下一 Step。

## 3. 管理执行过程

Pipeline 负责：

- 当前步骤调度
- 执行状态更新
- 异常处理
- 事件发布

## 4. 连接 Action 与 Tool

```
PlanStep → Action → ToolRegistry → Tool
```

Pipeline 负责连接，不直接执行业务。

---

# 四、Pipeline 不负责什么

1. **不负责任务规划**（属于 Planner）。
2. **不负责工具实现**（属于 Tool）。
3. **不负责业务判断**（属于 Action）。

---

# 五、执行模型

## 5.1 两种模式

Pipeline 提供两种执行模式：

| 模式 | 方法 | 说明 | V1 接线 |
|-|-|-|-|
| **节点模式** | `execute(agent, context, result)` | 通过 `PipelineNode` 链扩展能力，所有 `PipelineNode` Bean 自动收集 | 当前 RuntimeLifecycle 实际调用该模式 |
| **计划模式** | `executePlan(agent, context, plan)` | 直接按 ExecutionPlan 顺序执行 PlanStep，通过 ToolRegistry 查找 Tool | V1.1 已接入：ExecutorNode 检测到计划后委托执行 |

## 5.2 节点模式（当前运行时路径）

```
Pipeline.execute
   ↓
for each PipelineNode（@Order 保证顺序）:
   PlannerNode  → 生成 ExecutionPlan 并写入 context
   ExecutorNode → 若 context 存在 ExecutionPlan 则委托 executePlan() 执行，否则执行默认逻辑（AgentExecutor）
```

## 5.3 计划模式（标准执行路径）

```
Pipeline.executePlan
   ↓
plan.status = RUNNING
   ↓
for each PlanStep:
   1. 从 RuntimeData 按 inputMapping 提取入参
   2. 两阶段解析 Tool：matchCapabilities(action) → selectCapability
      → getToolMetadata(capabilityId, action) → selectTool → resolveTool
   3. tool.execute(input) 执行
   4. 结果按 outputKey 存入 RuntimeData
   5. 更新 Step 状态为 SUCCESS，推进 currentStep
   ↓
plan.status = FINISHED / FAILED
```

---

# 六、PlanStep 执行流程

单个 Step 生命周期：

```
PENDING
↓
RUNNING
↓
SUCCESS
或
FAILED
```

详细步骤（计划模式）：

1. 获取当前 Step
2. 从 RuntimeData 提取输入数据（inputMapping）
3. 两阶段解析 Tool（先选 Capability，再选 Tool，见 §7）
4. 执行能力（tool.execute）
5. 保存结果（outputKey → RuntimeData）
6. 更新状态
7. 发布事件
8. 记录 ExecutionHistory

---

# 七、Pipeline 核心执行逻辑（Execution Logic）

Pipeline 对单个 PlanStep 的执行遵循以下固定契约（伪代码），所有语言的实现必须遵循此逻辑：

```java
// 1. 获取当前待执行的 Step
PlanStep currentStep = executionPlan.getCurrentStep();

// 2. 准备输入参数（从 RuntimeData 中按 inputMapping 提取）
Map<String, Object> toolInput = new HashMap<>();
for (Map.Entry<String, String> entry : currentStep.getInputMapping().entrySet()) {
    String paramName = entry.getKey();        // Tool 需要的参数名
    String jsonPath = entry.getValue();       // 在 RuntimeData 中的位置
    Object value = context.getRuntimeData().getByPath(jsonPath);
    toolInput.put(paramName, value);
}

// 3. 两阶段解析 Tool（ADR-003：先选 Capability，再选 Tool）
//    阶段一：Action → 候选 Capability（Registry 能力匹配）
List<CapabilityMetadata> capCandidates = toolRegistry.matchCapabilities(currentStep.getAction());
String capabilityId = toolSelector.selectCapability(currentStep.getAction(), capCandidates, context);
//    阶段二：Capability 内 → 候选 Tool（Registry 提供 Metadata，决策层选择）
List<ToolMetadata> toolCandidates = toolRegistry.getToolMetadata(capabilityId, currentStep.getAction());
String toolId = toolSelector.selectTool(currentStep.getAction(), capabilityId, toolCandidates, context);
Tool tool = toolRegistry.resolveTool(capabilityId, toolId);   // 定位 Tool 实例
Object rawResult = tool.execute(toolInput);

// 4. 将结果存入 RuntimeData（使用 outputKey）
context.getRuntimeData().put(currentStep.getOutputKey(), rawResult);

// 5. 更新 Step 状态为 SUCCESS，推进 currentStep 索引
currentStep.setStatus(StepStatus.SUCCESS);
executionPlan.setCurrentStep(executionPlan.getCurrentStep() + 1);
```

> **现状说明**：上述 ToolRegistry 驱动逻辑由 `DefaultPipeline.executePlan()` 实现（计划模式），并已作为 V1.1 的标准执行路径接入运行时（ADR-009 收敛完成）：节点模式中 `PlannerNode` 先生成 ExecutionPlan，`ExecutorNode` 检测到计划后委托 `pipeline.executePlan()` 执行；无计划时才回退 `AgentExecutor`。

---

# 八、Pipeline 与 AgentContext 关系

Pipeline 不保存任务状态，状态属于 AgentContext。

```
AgentContext
|
|
ExecutionPlan
|
|
Pipeline
```

Pipeline 只读取和更新 Context。

---

# 九、数据流模型

PlanStep 不保存实际业务数据，它保存 Data Contract（数据契约）：

```
input:  serverMetric
output: analysisResult
```

实际数据保存于 AgentContext.RuntimeData：

```
Step1 output
   ↓
AgentContext.RuntimeData
   ↓
Step2 input
```

---

# 十、异常处理（Fail-Fast）

V1 采用 **Fail-Fast（快速失败）** 策略（ADR-007）：

```
Step Execute
↓
Failed
↓
Step.status = FAILED, 记录 errorMessage
↓
Plan.status = FAILED
↓
停止后续 Step，返回错误信息
```

不实现（V1）：自动 Retry、Reflection、RePlan。

未来演进：V2 通过扩展点（如 `FailureHandler` 接口）接入重试和反思。

---

# 十一、事件模型

Pipeline 通过 EventBus 发布事件（与代码一致）：

| 时机 | 事件 |
|-|-|
| Step 开始 | `PlanStepStartedEvent`（PLAN_STEP_STARTED） |
| Step 完成（成功/失败） | `PlanStepCompletedEvent`（PLAN_STEP_COMPLETED） |
| Plan 完成（成功/失败） | `ExecutionPlanCompletedEvent`（EXECUTION_PLAN_COMPLETED） |

EventBus 负责通知，Pipeline 负责流程。

---

# 十二、未来演进

## Version 1

线性执行：

```
A → B → C
```

## Version 2

条件执行：

```
A → Condition → B / C
```

## Version 3

DAG Workflow：

```
   B
A
   C
```

---

# 十三、总结

Pipeline 是 Agent Runtime 的执行核心。

核心原则：

1. ExecutionPlan 描述任务。
2. Pipeline 执行任务。
3. Tool 提供能力。
4. AgentContext 保存运行数据。
5. EventBus 负责通信。

一句话：

> Pipeline 不知道任务是什么，它只知道如何执行一个已经生成的计划。

---

# 相关架构原则

- AP-011: Pipeline 负责执行编排
- AP-013: PlanStep 是最小执行单位
- AP-016: ExecutionPlan 不绑定 Tool
- AP-033: Action 与 Tool 分离
- AP-028: 状态变化必须可观察
