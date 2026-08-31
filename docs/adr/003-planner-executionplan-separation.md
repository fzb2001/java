# ADR-003: Planner and ExecutionPlan Separation

## Status

Accepted

## Context

Agent 需要根据用户输入生成执行计划，并按照计划执行。为了实现职责分离和可扩展性，需要明确 Planner 和 ExecutionPlan 的边界。

## Decision

**Planner 与 ExecutionPlan 分离**:

1. **Planner** 负责：根据 Agent 定义和用户输入生成 ExecutionPlan
2. **ExecutionPlan** 负责：描述任务应该如何执行（目标、步骤、状态）
3. **Planner** 不负责执行，只负责规划
4. **ExecutionPlan** 不负责执行，只负责描述
5. **ExecutionPlan** 的生命周期属于 Runtime，由 Planner 创建，由 Pipeline 执行，由 Reflection 分析

## Consequences

**正面**:
- 职责清晰，符合单一职责原则
- Planner 可以独立替换（Rule Planner、LLM Planner、Workflow Planner）
- ExecutionPlan 可以被多个模块共享和分析
- 支持"规划不执行"原则

**负面**:
- 需要维护额外的模型对象

## Related Principles

- AP-009: Planner 负责规划，不负责执行
- AP-021: Tool 调用必须经过管理层（Planner 不调用 Tool）
- AP-031: Planner 支持多种规划模式
- AP-027: ExecutionPlan Creator ≠ Owner
- AP-005: Plan 与 State 概念分离