# RuntimeLifecycle ADR（Architecture Decision Record）

> Module: Agent Runtime Core
>
> Version: 1.0
>
> Status: Accepted

---

# ADR-001：为什么需要独立的 RuntimeLifecycle？

## Status

Accepted

## Context

Runtime 承担总调度职责。若直接把 Pipeline 调用、阶段状态管理、异常处理全部内聚在 Runtime 中，Runtime 会越来越重，且无法优雅扩展钩子。

## Decision

引入独立的 RuntimeLifecycle 接口与实现：

```
Runtime → RuntimeLifecycle → Pipeline
```

Runtime 只负责 start / execute / finish / failed 的调用顺序，Lifecycle 负责阶段转换与 Pipeline 调用。

## Consequence

- Runtime 保持轻量稳定。
- 生命周期逻辑可独立演进（阶段事件、钩子、重试）。

## Related Principles

- AP-001: Runtime 是协调中心，而不是执行中心

---

# ADR-002：为什么 LifecycleStage 与 State 分离？

## Status

Accepted

## Context

"运行时处于哪个阶段"（启动中、执行中、收尾中）与"Agent 处于什么状态"（CREATED / RUNNING / FINISHED / FAILED）是两个不同维度，混用会导致语义混乱。

## Decision

- `LifecycleStage`（INITIALIZED / STARTED / EXECUTING / FINISHED / FAILED / CANCELLED）由 RuntimeLifecycle 内部维护。
- `State`（CREATED / RUNNING / FINISHED / FAILED）写入 AgentContext，供外部观察。

## Consequence

阶段与状态各司其职，可独立演进。

## Related Principles

- AP-005: Agent 生命周期与任务生命周期分离

---

# ADR-003：为什么 Pipeline 调用收敛在 execute() 阶段？

## Status

Accepted

## Context

如果 start / finish 也包含执行逻辑，生命周期边界会模糊。

## Decision

只有 execute() 阶段调用 Pipeline，start / finish 只做初始化与收尾。

## Consequence

生命周期阶段职责单一，便于测试与扩展。

## Related Principles

- AP-011: Pipeline 负责执行编排
