# ADR-001: Modular Monolith Architecture

## Status

Accepted

## Context

Mini Enterprise Agent Platform 需要构建一个能够持续演进的企业级 Agent Runtime。

在项目初期，面临架构选择：
- **微服务架构**: 高复杂度，初期开发成本高
- **单体应用**: 难以扩展，后续拆分困难
- **模块化单体**: 平衡复杂度和扩展性

## Decision

选择 **Modular Monolith（模块化单体）** 架构：

1. 将平台划分为独立模块（runtime、planner、memory、tool、llm、reflection、workflow、mcp、trace、event）
2. 每个模块拥有独立的职责和目录结构（api、domain、infrastructure、config）
3. 模块之间通过接口和 AgentContext 进行通信
4. 保持单一代码库，便于开发和测试
5. 未来可根据需要独立拆分为微服务

## Consequences

**正面**:
- 降低初期开发复杂度
- 便于快速迭代和测试
- 模块边界清晰，职责明确
- 未来可平滑演进为微服务

**负面**:
- 需要严格遵守模块间通信原则
- 需要持续维护模块独立性

## Related Principles

- AP-022: 能力必须可扩展（新增能力不修改核心）
- AP-003: 模块之间通过明确边界通信（模块禁止循环依赖）
- AP-023: 优先设计边界，再设计实现（模块遵循统一结构）