# EventBus ADR（Architecture Decision Record）

> Module: Agent Runtime Core
>
> Version: 1.0
>
> Status: Accepted

---

# ADR-001：为什么模块间状态通知走 EventBus 而不是直接调用？

## Status

Accepted

## Context

执行过程中的状态变化（步骤开始、完成等）需要被 Monitoring、Debug、Reflection 等模块感知。

直接调用会让发布方依赖所有订阅方，耦合高、难扩展。

## Decision

引入 EventBus 作为事件发布 / 订阅中心。Pipeline 只发布事件，不感知订阅者。

## Consequence

- 发布方与订阅方完全解耦。
- 新增订阅者无需修改发布方。
- 事件可作为可观察性数据源。

## Related Principles

- AP-004: EventBus 负责事件传播
- AP-028: 状态变化必须可观察

---

# ADR-002：为什么 V1 事件只定义三个？

## Status

Accepted

## Context

状态变化点很多（Agent 生命周期、计划、步骤、Tool 调用），全部定义会产生大量事件类。

## Decision

V1 只定义三个核心执行事件：

```
PlanStepStartedEvent
PlanStepCompletedEvent
ExecutionPlanCompletedEvent
```

覆盖 Pipeline 执行主链路，其余（生命周期事件、Tool 执行事件）按需在 V2 扩展。

## Consequence

- 事件模型保持简单。
- 主链路可观察性已具备。

## Related Principles

- AP-025: 避免过早复杂化

---

# ADR-003：为什么 V1 使用同步进程内事件？

## Status

Accepted

## Context

异步事件、跨进程事件能提高吞吐，但引入复杂度。

## Decision

V1 使用同步进程内事件（线程安全容器存储订阅者），事件发布阻塞调用方。

## Consequence

- 简单可靠，易于调试。
- 发布失败不影响执行（Pipeline 中事件发布包在 try-catch 内）。
- V2 可演进为异步 / 跨进程。

## Related Principles

- AP-025: 避免过早复杂化
