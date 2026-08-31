# ADR-002: Pipeline Execution Model

## Status

Accepted

## Context

Agent Runtime 需要执行多个能力模块（Planner、LLM、Tool、Memory、Reflection等），这些模块需要按照一定顺序执行，并且需要支持动态扩展。

## Decision

采用 **Pipeline（流水线）** 执行模型：

1. Pipeline 是执行链的组织者，负责维护执行顺序
2. 所有能力模块实现 `PipelineNode` 接口
3. Pipeline 通过 Spring 的 `@Autowired List<PipelineNode>` 自动收集所有节点
4. Pipeline 不关心节点的业务逻辑，只负责调度执行顺序
5. 新增能力只需新增 Node，无需修改 Pipeline 核心逻辑

## Consequences

**正面**:
- 符合开闭原则，扩展无需修改核心
- 节点可插拔，支持动态配置
- 执行顺序清晰，易于追踪和调试
- 天然支持按顺序执行多个能力

**负面**:
- 当前仅支持顺序执行，不支持并行和条件分支（V1 限制）

## Related Principles

- AP-011: Pipeline 负责执行编排
- AP-002: Runtime / Pipeline 不理解业务
- AP-022: 能力必须可扩展（通过 Node 扩展）
- AP-032: Pipeline 支持执行模型演进