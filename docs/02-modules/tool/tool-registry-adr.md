# Tool / ToolRegistry ADR（Architecture Decision Record）

> Module: Agent Runtime Core
>
> Version: 1.0
>
> Status: Accepted

---

# ADR-001：为什么 Tool 需要通过 ToolRegistry 管理？

## Status

Accepted

## Context

如果 PlanStep 直接绑定 Tool 实例，任务计划和能力实现耦合，新增 / 替换 Tool 需要修改计划。

## Decision

引入 ToolRegistry，Pipeline 通过 action 字符串查找 Tool：

```
PlanStep → Action → ToolRegistry → Tool
```

## Consequence

- Tool 可替换、可动态选择。
- 计划（What）与实现（How）解耦。

## Related Principles

- AP-016: ExecutionPlan 不绑定 Tool
- AP-033: Action 与 Tool 分离

---

# ADR-002：为什么新增 Tool 不需要修改核心代码？

## Status

Accepted

## Context

能力清单会不断增长（MQTT、SNMP、HTTP…），若新增能力要改 Runtime / Pipeline，扩展成本高。

## Decision

DefaultToolRegistry 通过 Spring `@Autowired List<Tool>` 自动收集所有 Tool Bean，新增 Tool 只需添加 `@Component`。

## Consequence

- 符合开闭原则。
- 能力注册即插即用。

## Related Principles

- AP-022: 能力必须可扩展

---

# ADR-003：为什么 Tool 调用必须经过管理层？

## Status

Accepted

## Context

若 LLM / 业务逻辑直接调用 Database、API，会绕过统一的参数校验、权限、追踪。

## Decision

Tool 调用统一收敛到 Pipeline → ToolRegistry → Tool 链路（AP-021）。

## Consequence

- 统一入参准备（inputMapping）。
- 统一记录 ExecutionHistory 与事件。
- 后续可统一加权限、限流、追踪。

## Related Principles

- AP-021: Tool 调用必须经过管理层
