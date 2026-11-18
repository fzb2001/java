# ExecutionPlan ADR（Architecture Decision Record）

> Module：ExecutionPlan
>
> Version：1.1
>
> Status：Accepted

---

# ADR-001：为什么需要 ExecutionPlan？

## Status

Accepted

## Context（背景）

Agent Runtime 需要处理复杂任务，用户请求和最终执行之间存在任务拆解、多步骤执行、状态变化、中间结果。

如果 Runtime 直接执行用户请求，会导致执行逻辑混乱、无法追踪任务状态、无法支持复杂任务。

## Decision（决定）

引入 ExecutionPlan 作为 Runtime 的核心执行模型：

```
User Request → ExecutionPlan
```

Runtime 后续围绕 ExecutionPlan 执行。

## Consequence（影响）

- 任务规划和执行解耦。
- 支持复杂任务。
- 支持状态管理。

## Related Principles

- AP-010: ExecutionPlan 是执行核心对象

---

# ADR-002：ExecutionPlan 为什么属于 Runtime，而不是 Planner？

## Status

Accepted

## Context

Planner 创建 ExecutionPlan，容易误认为 `Planner owns ExecutionPlan`。但 ExecutionPlan 生命周期贯穿 Planner、Pipeline、Reflection、Runtime。

## Decision

ExecutionPlan 属于 Runtime 管理。Planner 是 Creator（创建者），不是 Owner（拥有者）。

## Consequence

未来 Planner 可以替换，但 ExecutionPlan 保持稳定。

## Related Principles

- AP-027: Creator 与 Owner 分离

---

# ADR-003：为什么 Planner 只负责生成 ExecutionPlan？

## Status

Accepted

## Context

如果 Planner 直接执行（`Planner → Tool → Result`），会导致规划和执行耦合。

## Decision

Planner 只负责 What（做什么），Runtime / Pipeline 负责 How（怎么做）。

## Consequence

Planner 可以支持 Rule / LLM / Hybrid，而 Runtime 不需要改变。

## Related Principles

- AP-009: Planner 负责规划，不负责执行

---

# ADR-004：为什么 ExecutionPlan 不保存 Tool？

## Status

Accepted

## Context

一种设计是 `PlanStep.Tool = queryDevice`，但这会导致 Plan 和执行能力绑定。

## Decision

ExecutionPlan 只描述任务目标，不描述具体执行能力。

例如保存 `分析服务器异常`，不保存 `调用 CpuAnalyzerTool`。

## Consequence

Runtime 可以动态选择 Tool / LLM / MCP / Workflow Node。

## Related Principles

- AP-016: ExecutionPlan 不绑定 Tool

---

# ADR-005：为什么 ExecutionPlan 和 ExecutionState 概念分离？

## Status

Accepted

## Context

ExecutionPlan 描述"应该怎么执行"，ExecutionState 描述"现在执行到哪里"，二者生命周期不同。

## Decision

概念上拆分 `ExecutionPlan + ExecutionState`，但 V1 实现阶段允许合并（status / currentStep 内嵌于 ExecutionPlan）。

## Consequence

未来支持：多次执行同一个计划、任务恢复、定时任务、历史执行记录。

## Related Principles

- AP-005: Agent 生命周期与任务生命周期分离

---

# ADR-006：为什么 V1 使用线性 PlanStep？

## Status

Accepted

## Context

复杂 Workflow 可能需要分支、并行、循环。

## Decision

V1 使用 `List<PlanStep>` 表示线性执行，避免提前实现 Workflow 引擎。

## Reason

当前目标是验证 Runtime 基础执行链。

## Consequence

未来可以演进：`List → DAG`。

## Related Principles

- AP-025: 避免过早复杂化
- AP-032: Pipeline 支持执行模型演进

---

# ADR-007：为什么 ExecutionPlan 是领域对象，而不是 DTO？

## Status

Accepted

## Context

普通系统中对象经常只是数据传输，但 Agent Runtime 中 ExecutionPlan 会参与状态变化、生命周期管理、执行调度。

## Decision

ExecutionPlan 属于 Core Domain Model，不是简单 DTO。

## Consequence

它应该有明确职责、生命周期、领域规则。

## Related Principles

- AP-023: 优先设计边界，再设计实现

---

# 总结

ExecutionPlan 的核心设计原则：

1. ExecutionPlan 是 Runtime 的核心领域对象。
2. Planner 创建 ExecutionPlan，但不拥有它。
3. Planner 负责 What，Runtime 负责 How。
4. ExecutionPlan 描述任务，不描述执行方式。
5. ExecutionPlan 和 ExecutionState 概念分离。
6. V1 简化实现，未来支持 Workflow / DAG 演进。
