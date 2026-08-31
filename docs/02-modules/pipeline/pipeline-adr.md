# Pipeline ADR（Architecture Decision Record）

> Module: Pipeline
>
> Version: 1.1
>
> Status: Accepted

---

# ADR-001：为什么引入 Pipeline？

## Status

Accepted

## Context

Agent 任务由多个步骤组成。如果 Runtime 直接执行 `Runtime → Step → Tool`，Runtime 会承担过多职责。

## Decision

增加 Pipeline 作为独立执行层：

```
Runtime → Pipeline → ExecutionPlan → PlanStep
```

## Consequence

- Runtime 保持稳定。
- 执行逻辑独立演进。

## Related Principles

- AP-011: Pipeline 负责执行编排

---

# ADR-002：Pipeline 输入必须是 ExecutionPlan

## Status

Accepted

## Context

Pipeline 需要执行任务，但 User Request 不是执行结构。

## Decision

Pipeline 只接受 ExecutionPlan，不接受 UserMessage。

## Consequence

Planner 与 Pipeline 解耦。

## Related Principles

- AP-010: ExecutionPlan 是执行核心对象

---

# ADR-003：Pipeline 不拥有状态

## Status

Accepted

## Context

Pipeline 执行过程中需要状态，但 Pipeline 实例生命周期可能短暂。

## Decision

状态保存于 AgentContext（ExecutionPlan / RuntimeData / ExecutionHistory），Pipeline 只操作状态。

## Consequence

支持：任务恢复、分布式执行、历史查询。

## Related Principles

- AP-007: AgentContext 是运行状态空间

---

# ADR-004：PlanStep 是 V1 执行单位

## Status

Accepted

## Context

复杂 Agent 可能存在 Action / Node / Workflow，但当前系统需要先建立基础执行链。

## Decision

V1 以 PlanStep 作为最小执行单位：

```
Pipeline → PlanStep
```

## Consequence

未来可以升级：`PlanStep → Action → Node`。

## Related Principles

- AP-013: PlanStep 是最小执行单位

---

# ADR-005：Pipeline 不直接绑定 Tool

## Status

Accepted

## Context

如果 PlanStep 直接绑定 Tool（如 SNMPTool），会导致任务计划和能力实现耦合。

## Decision

采用：

```
PlanStep → Action → ToolRegistry → Tool
```

## Consequence

支持：Tool 替换、动态选择、多能力实现。

## Related Principles

- AP-016: ExecutionPlan 不绑定 Tool
- AP-033: Action 与 Tool 分离

---

# ADR-006：事件驱动辅助 Pipeline

## Status

Accepted

## Context

执行过程中需要日志、监控、状态同步。

## Decision

Pipeline 发布事件：

```
PlanStepStartedEvent
PlanStepCompletedEvent
ExecutionPlanCompletedEvent
```

EventBus 负责传播。

## Consequence

系统具备可观察性（Monitoring / Debug / Reflection）。

## Related Principles

- AP-028: 状态变化必须可观察

---

# ADR-007：Pipeline V1 执行失败策略（Fail-Fast）

## Status

Accepted

## Context

Agent 任务执行过程中，Tool 可能因网络超时、数据不存在等原因失败。

## Decision

V1 阶段，为了快速验证 Runtime 核心链路，采用 **Fail-Fast（快速失败）** 策略：

1. 当某个 PlanStep 执行抛出异常时，Pipeline 立即捕获异常。
2. 将当前 Step 状态标记为 `FAILED`，记录 `errorMessage`。
3. 将 ExecutionPlan 整体状态标记为 `FAILED`。
4. 停止后续所有 Step 的执行，返回错误信息给上层 Runtime。

**不实现**：自动 Retry、Reflection、RePlan。

## Consequence

- 优点：V1 Pipeline 逻辑极其简单，稳定可靠，易于生成代码。
- 缺点：不具备自主修复能力。
- 未来演进：V2 将在 Reflection 模块成熟后，通过 `FailureHandler` 接口接入重试和反思逻辑。

## Related Principles

- AP-029: Agent 系统必须支持失败恢复（V2 目标）

---

# ADR-008：Pipeline 未来支持 Workflow 演进

## Status

Accepted

## Context

当前 `List<PlanStep>` 只能表达线性流程。

## Decision

V1 保持简单，未来演进：`List → DAG → Workflow Engine`。

## Consequence

避免过早复杂化。

## Related Principles

- AP-025: 避免过早复杂化
- AP-032: Pipeline 支持执行模型演进

---

# ADR-009：节点模式与计划模式的收敛

## Status

Accepted

## Context

Pipeline 曾存在两套 PlanStep 执行逻辑：

- **节点模式**（`execute()` + `ExecutorNode`）：RuntimeLifecycle 实际调用，`ExecutorNode` 曾通过 `stepId` 分支硬编码执行默认步骤。
- **计划模式**（`executePlan()`）：通过 ToolRegistry + inputMapping + outputKey 执行，是文档定义的 V1 标准路径，但最初未接入执行链路。

两套逻辑并存，容易造成行为不一致，且事件 / ExecutionHistory / ToolRegistry 在真实运行时中不生效。

## Decision

V1.1 采用方案 1 完成收敛：

- 节点模式负责"扩展编排"，计划模式负责"计划执行"。
- `ExecutorNode`（@Order(2)）检测到 context 存在 ExecutionPlan 时，委托 `pipeline.executePlan()` 执行；无计划时回退 `AgentExecutor`。
- `PlannerNode`（@Order(1)）先于 ExecutorNode 生成 ExecutionPlan。
- `ExecutorNode` 通过显式构造器 + 参数级 `@Lazy Pipeline` 破除 Pipeline ↔ PipelineNode 的循环依赖。

## Consequence

- 消除重复逻辑，行为唯一。
- ToolRegistry 路径（inputMapping / outputKey / 事件 / ExecutionHistory）在真实运行时中真正生效。
- 由 `DefaultPipeline.executePlan()` 在成功后写入 `plan.result`（最后一步输出），`RuntimeResult.data` 返回最终报告。

## Related Principles

- AP-011: Pipeline 负责执行编排
- AP-023: 优先设计边界，再设计实现

---

# Summary

Pipeline 设计原则：

1. Pipeline 负责执行，不负责规划。
2. Pipeline 负责流程，不负责业务。
3. Pipeline 调度 PlanStep。
4. Pipeline 通过 Context 获取数据。
5. Pipeline 通过 EventBus 通信。
