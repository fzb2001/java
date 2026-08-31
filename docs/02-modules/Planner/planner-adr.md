# Planner ADR（Architecture Decision Record）

> Module：Planner
>
> Version：1.1
>
> Status：Accepted

---

# ADR-001：为什么需要 Planner？

## Status

Accepted

## Context

Runtime 不应该直接理解用户请求。

## Decision

增加 Planner 将用户请求转换为 ExecutionPlan。

## Consequence

Runtime 与用户意图解耦，后续演进无需修改 Runtime。

## Related Principles

- AP-009: Planner 负责规划，不负责执行

---

# ADR-002：为什么 Planner 不负责执行？

## Status

Accepted

## Context

若 Planner 直接执行任务，会破坏职责分离。

## Decision

遵循职责分离原则：Planner 负责 What，Runtime 负责 How。

## Consequence

Planner 可以独立替换，不影响执行链路。

## Related Principles

- AP-009: Planner 负责规划，不负责执行

---

# ADR-003：为什么 Planner 返回 ExecutionPlan？

## Status

Accepted

## Context

Planner 与 Pipeline 之间需要一个统一的数据交换模型。

## Decision

ExecutionPlan 作为 Runtime 的统一执行说明书，统一 Planner 与 Pipeline 之间的数据交换。

## Consequence

Rule / LLM / Hybrid 多种 Planner 输出统一结构。

## Related Principles

- AP-010: ExecutionPlan 是执行核心对象

---

# ADR-004：为什么 Planner 不依赖 Tool？

## Status

Accepted

## Context

Planner 负责规划，不负责执行。

## Decision

Tool 属于执行阶段，由 Pipeline 通过 ToolRegistry 决定调用。Planner 不依赖 Tool。

## Consequence

计划与能力实现解耦，支持动态选择 Tool。

## Related Principles

- AP-016: ExecutionPlan 不绑定 Tool
- AP-021: Tool 调用必须经过管理层

---

# ADR-005：为什么 Planner 可以演进？

## Status

Accepted

## Context

规划策略可能随业务发展变化。

## Decision

Planner 可以采用 Rule、LLM、Hybrid 等不同实现，所有实现必须返回统一的 ExecutionPlan。

## Consequence

Runtime 不需要修改，即可切换规划策略。

## Related Principles

- AP-031: Planner 支持多种规划模式
- AP-027: Creator 与 Owner 分离
