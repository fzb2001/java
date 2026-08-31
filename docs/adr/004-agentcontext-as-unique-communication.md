# ADR-004: AgentContext as Unique Communication Channel

## Status

Accepted

## Context

多个模块（Planner、LLM、Tool、Memory、Reflection）需要共享数据和状态。直接模块间调用会导致耦合度高，难以维护和扩展。

## Decision

**AgentContext 作为唯一共享上下文**:

1. AgentContext 是 Agent Runtime 执行过程中的唯一上下文载体
2. 所有模块只通过 AgentContext 共享数据
3. AgentContext 只保存运行数据，不包含业务逻辑
4. 禁止模块之间直接调用
5. AgentContext 包含：executionPlan、runtimeData、executionHistory、state、variables 及元数据字段（conversationId / userId / traceId / source）

## Consequences

**正面**:
- 模块之间完全解耦
- 数据流向清晰，易于追踪
- 支持动态变量传递
- 便于测试和调试

**负面**:
- 需要设计良好的数据结构
- 需要注意上下文的线程安全

## Related Principles

- AP-007: AgentContext 是运行状态空间
- AP-012: Context 负责数据共享，Event 负责状态通知
- AP-034: Context 必须保持最小化（不承载业务、不承载领域行为）