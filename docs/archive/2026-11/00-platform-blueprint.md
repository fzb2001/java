# Mini Agent Runtime Platform Blueprint

Version: 2.2

Status: Architecture Stable

---

# 1. 项目定位

Mini Agent Runtime 是一个企业级 Agent 执行基础框架。

目标：

不是实现一个聊天机器人。

而是构建一个能够进行：

- 任务理解
- 自动规划
- 工具调用
- 状态管理
- 执行恢复
- 自我反思

的 Agent Runtime。

---

# 2. 核心设计思想

整个系统采用：

- **Layered Architecture**（分层架构）
- **Event Driven Architecture**（事件驱动架构）
- **Capability Based Architecture**（能力抽象架构）

核心思想：

- Runtime 负责协调。
- Lifecycle 负责生命周期。
- Planner 负责规划。
- Pipeline 负责执行。
- Tool 负责提供能力。

---

# 3. 总体架构

```
            User
             |
             |
     Conversation Layer
     （对话层）
             |
             |
     Agent Runtime
             |
   Create AgentContext
             |
   -------------------
   Lifecycle
   Planner
   Pipeline
   EventBus
   -------------------
             |
     Execution Layer
             |
   ExecutionPlan
             |
   PlanStep
             |
   Action
             |
   Tool / LLM / Memory
             |
         Result
```

---

# 4. 系统分层

## 4.1 Conversation Layer（对话层）

职责：

负责人与 Agent 之间的交流。

包含：

- Session
- Conversation
- Message History

保存：

用户历史消息。

不负责：

任务执行。

数据：

长期持久化。

---

## 4.2 Runtime Layer（运行层）

Runtime 是整个 Agent 的生命周期管理中心。

负责：

- 创建 AgentContext
- 调度 RuntimeLifecycle
- 调度模块
- 事件协调

Runtime 不负责：

- 业务执行
- Tool 调用
- 任务规划

---

## 4.3 RuntimeLifecycle（运行生命周期）

RuntimeLifecycle 负责 Agent 一次执行的阶段管理。

执行流程：

```
start() → execute() → finish() / failed()
```

阶段枚举 `LifecycleStage`：

`INITIALIZED` → `STARTED` → `EXECUTING` → `FINISHED` / `FAILED`

职责：

- 管理执行阶段转换
- 调用 Pipeline 执行
- 处理异常情况

详见：[RuntimeLifecycle 模块文档](../02-modules/lifecycle/runtime-lifecycle.md)

---

## 4.4 AgentContext（运行上下文）

AgentContext 是一次 Agent 执行过程中的共享状态空间。

结构（V1，与代码一致）：

```
AgentContext
├── conversationId       会话 ID
├── userInput            用户输入
├── variables            会话动态变量
├── state                执行状态（State 枚举）
├── executionPlan        ExecutionPlan
├── runtimeData          RuntimeData（业务数据）
├── executionHistory     ExecutionHistory（执行轨迹）
├── agentId              Agent ID
├── userId               用户 ID
├── traceId              全链路追踪 ID
└── source               调用来源（WEB / API / CRON）
```

注意：

AgentContext ≠ ConversationContext。

Conversation 负责历史交流，AgentContext 负责当前任务执行。

---

## 4.5 Planner（规划器）

职责：

将用户目标转换成 ExecutionPlan。

输入：

- Agent 定义
- AgentContext（UserInput / Metadata）

输出：

- ExecutionPlan

Planner 不执行任务。

---

## 4.6 ExecutionPlan（执行计划）

ExecutionPlan 是 Agent 执行过程的核心描述。

它定义：

- 目标
- 执行步骤
- 执行状态
- 当前进度
- 最终结果

生命周期：

```
Planner 创建
↓
Pipeline 执行
↓
状态更新
↓
Reflection 分析（V2）
↓
完成
```

ExecutionPlan 不属于 Planner，Planner 只是创建者。

---

## 4.7 Pipeline（执行流水线）

Pipeline 是执行编排器。

职责：

```
读取 ExecutionPlan
↓
执行 PlanStep
↓
调用 Action / Tool
↓
更新 Context
↓
进入下一 Step
```

Pipeline 不负责：

- 规划
- 业务判断
- Tool 实现

Pipeline 支持两种执行模式：

- **节点模式（execute）**：通过 `PipelineNode` 链扩展，当前 V1 运行时接线使用该模式（PlannerNode → ExecutorNode）。
- **计划模式（executePlan）**：直接按 PlanStep 顺序，通过 ToolRegistry 查找并执行 Tool（设计的 V1 标准路径）。

---

## 4.8 PlanStep（执行步骤）

PlanStep 是 ExecutionPlan 的最小执行单位。

包含（V1，与代码一致）：

- stepId
- name
- description
- action（能力标识，如 `QUERY_METRIC`）
- inputMapping（数据契约，JsonPath → Tool 入参）
- outputKey（结果存入 RuntimeData 的键）
- status
- result
- errorMessage

示例：

```
Step1: 获取服务器指标
Step2: 分析异常原因
Step3: 生成报告
```

---

## 4.9 Action（动作抽象）

Action 表示：需要完成什么能力。

例如：

```
QUERY_DEVICE
ANALYZE_METRIC
GENERATE_REPORT
```

Action 不关心具体实现。

---

## 4.10 Tool Layer（工具层）

Tool 提供实际能力。

例如：

- HTTP API
- Database
- SNMP
- MQTT
- File System

关系：

```
PlanStep
↓
Action
↓
ToolRegistry
↓
Tool
```

---

## 4.11 EventBus（事件总线）

负责模块之间事件通信。

V1 事件目录（与代码一致）：

- `PlanStepStartedEvent`（PLAN_STEP_STARTED）
- `PlanStepCompletedEvent`（PLAN_STEP_COMPLETED）
- `ExecutionPlanCompletedEvent`（EXECUTION_PLAN_COMPLETED）

EventBus 负责通知，不负责业务。

---

# 5. 核心数据流

完整执行流程：

```
User Request
↓
Conversation Layer
↓
Runtime
↓
Create AgentContext
↓
RuntimeLifecycle.start
↓
Pipeline
↓
PlannerNode（生成 ExecutionPlan）
↓
ExecutorNode（执行 PlanStep）
↓
Tool / LLM
↓
Update AgentContext / RuntimeData
↓
RuntimeLifecycle.finish / failed
↓
Final Response
```

---

# 6. 全局状态枚举总览（Global State Enums）

为避免歧义，V1 版本所有状态值统一定义如下（与代码一致）：

| 层级 | 枚举名 | 可选值 |
|-|-|-|
| **Runtime Lifecycle Stage**（运行时阶段） | `LifecycleStage` | `INITIALIZED`, `STARTED`, `EXECUTING`, `FINISHED`, `FAILED`, `CANCELLED` |
| **Agent State**（Agent 执行状态） | `State` | `CREATED`, `RUNNING`, `FINISHED`, `FAILED` |
| **Execution State**（计划状态） | `PlanStatus` | `CREATED`, `RUNNING`, `STEP_EXECUTING`, `REFLECTION`, `FINISHED`, `FAILED` |
| **Step State**（步骤状态） | `PlanStepStatus` | `PENDING`, `RUNNING`, `SUCCESS`, `FAILED`, `SKIPPED` |

> **V1 特别说明**：
> - `PlanStatus.REFLECTION` 已在枚举中定义，但 V1 Pipeline 不会主动进入（Reflection 模块属于 V2）。
> - `LifecycleStage.CANCELLED` 预留给 V2 的人机交互或异步审批场景，V1 不触发。

---

# 7. 数据模型关系

```
Conversation
|
|
Runtime Request
|
|
AgentContext
|        \
|         \____ RuntimeData / ExecutionHistory
|
ExecutionPlan
|
|
PlanStep
|
|
Action
|
|
Tool
```

---

# 8. 未来演进方向

## Version 1

单 Agent 执行。

```
One Agent
One Context
One Plan
```

## Version 2

增加：

- Memory
- Reflection
- Persistence

## Version 3

支持 Multi Agent：

```
Parent Agent
|
|
Child Agent
```

---

# 9. 核心原则

1. Runtime 负责协调，不负责业务。
2. Planner 负责规划，不负责执行。
3. ExecutionPlan 描述任务，不绑定实现。
4. Pipeline 负责执行，不负责思考。
5. Action 负责能力抽象。
6. Tool 负责具体能力。
7. AgentContext 保存运行状态。
8. ConversationContext 保存历史交流。
9. RuntimeLifecycle 管理执行生命周期。
