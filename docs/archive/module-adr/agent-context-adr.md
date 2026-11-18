# AgentContext ADR（Architecture Decision Record）

> Module: Agent Runtime Core
>
> Version: 1.1
>
> Status: Accepted

---

# ADR-001：AgentContext 与 ConversationContext 分离

## Status

Accepted

## Context

早期 Agent 设计容易把聊天记录等同于 Agent 上下文。但企业 Agent 包含 Planner、Pipeline、Tool、Reflection，需要大量运行状态。

## Decision

拆分：

- ConversationContext 负责历史对话。
- AgentContext 负责任务执行。

## Consequence

支持：多任务执行、长会话、Runtime 演进。

## Related Principles

- AP-006: Conversation Context 与 Runtime Context 分离
- AP-036: Conversation Context 属于独立领域

---

# ADR-002：一个 AgentContext 对应一个 ExecutionPlan

## Status

Accepted

## Context

多个 Plan 放入一个 Context 会导致状态混乱、数据隔离困难、生命周期复杂。

## Decision

V1：一个 Context 只负责一次执行：

```
AgentContext
|
ExecutionPlan
```

## Consequence

未来多任务通过 Multi-Agent 或多个 AgentContext 解决。

## Related Principles

- AP-008: 一个 AgentContext 对应一个 ExecutionPlan

---

# ADR-003：RuntimeData 与 ExecutionHistory 分离

## Status

Accepted

## Context

执行过程中产生业务结果和执行记录，二者用途不同。

## Decision

拆分：

- RuntimeData 保存业务数据。
- ExecutionHistory 保存执行轨迹。

## Consequence

支持：Reflection、Monitoring、Debug。

## Related Principles

- AP-018: RuntimeData 与 ExecutionHistory 分离

---

# ADR-004：RuntimeData V1 使用 Object

## Status

Accepted

## Context

Agent 任务具有高度动态性，编译期无法确定所有数据类型。

## Decision

V1 使用 `Map<String, Object>`。

## Future

升级：DataSchema、Validation、DataObject。

## Consequence

快速支持动态任务。

## Related Principles

- AP-038: RuntimeData 未来支持 Schema

---

# ADR-005：AgentContext 不是永久存储

## Status

Accepted

## Context

Context 包含运行状态和中间数据，不适合作为长期存储。

## Decision

V1 为内存对象，未来引入 Persistence Layer。

## Consequence

支持任务恢复、历史查询。

## Related Principles

- AP-019: AgentContext 不是长期存储

---

# ADR-006：LLM 不直接使用完整 AgentContext

## Status

Accepted

## Context

AgentContext 包含大量内部状态，直接发送会浪费 Token、暴露内部结构。

## Decision

由 Runtime 构建 LLM Context，来源：Conversation + Memory + AgentContext。

## Consequence

提高安全性、可控性、扩展性。

## Related Principles

- AP-020: LLM 不是系统核心控制器
- AP-034: Context 必须保持最小化

---

# ADR-007：V1 不使用 ExecutionContext / Metadata 包装类

## Status

Accepted

## Context

早期设计将 AgentContext 划分为 ExecutionContext、RuntimeData、ExecutionHistory、Metadata 四部分。

## Decision

V1 实现中移除 `ExecutionContext` / `Metadata` 包装类，`executionPlan`、`runtimeData`、`executionHistory` 及元数据字段（agentId / userId / traceId / source）直接挂在 AgentContext 上。

## Consequence

- 减少对象层级，读写更直接。
- RuntimeData / ExecutionHistory 语义保持不变。
- 未来若需要独立状态管理，可重新抽出。

## Related Principles

- AP-034: Context 必须保持最小化

---

# Summary

AgentContext 设计原则：

1. Runtime Context 与 Conversation Context 分离。
2. 一个 Context 对应一次任务执行。
3. 数据与执行记录分离。
4. 动态数据允许 Object。
5. LLM 通过 Context Builder 获取信息。
