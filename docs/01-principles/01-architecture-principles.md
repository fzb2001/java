\# Architecture Principles（架构设计原则）



> Version：1.0

>

> Status：Stable

>

> Last Update：2026-07

>

> 本文档定义 Mini Enterprise Agent Platform 的核心架构原则。

> 所有模块设计、代码实现、架构演进必须遵循本文档。

> 如需修改，请先进行 Architecture Review（架构评审）。



\---



\# 一、设计目标（Design Goals）



Mini Enterprise Agent Platform 的目标不是开发一个聊天机器人，而是构建一个能够持续演进的企业级 Agent Runtime。



平台必须满足：



\- 可扩展（Extensible）

\- 可维护（Maintainable）

\- 可组合（Composable）

\- 可测试（Testable）

\- 可演进（Evolvable）

\- 高内聚、低耦合（High Cohesion, Low Coupling）



所有架构设计均围绕以上目标展开。



\---



\# 二、总体原则（Global Principles）



\## AP-001 Runtime 是平台唯一执行入口



整个系统只有一个 Runtime。



所有请求必须经过 Runtime。



禁止任何模块绕过 Runtime。



\---



\## AP-002 Runtime 不包含业务逻辑



Runtime 只负责：



\- 生命周期管理

\- Pipeline 调度

\- 异常处理

\- 执行入口



Runtime 不理解：



\- Tool

\- LLM

\- CPU

\- Server

\- Report

\- Memory



\---



\## AP-003 Runtime 保持稳定



新增能力不得修改 Runtime 核心逻辑。



优先采用扩展，而不是修改。



遵循：



Open Closed Principle（开闭原则）



\---



\# 三、Pipeline Principles（流水线原则）



\## AP-004 Pipeline 只负责执行顺序



Pipeline 决定：



谁先执行。



谁后执行。



Pipeline 不负责业务。



\---



\## AP-005 Pipeline 不理解业务



Pipeline 不关心：



CPU



邮件



数据库



AI



Workflow



Pipeline 只执行 Node。



\---



\## AP-006 Pipeline 通过 Node 扩展能力



任何新增能力，应优先新增 Node。



而不是修改 Pipeline。



例如：



PlannerNode



ToolNode



MemoryNode



ReflectionNode



\---



\# 四、Node Principles（节点原则）



\## AP-007 一个 Node 只负责一种能力



Node 必须职责单一。



禁止一个 Node 同时负责：



Planner



Tool



Memory



\---



\## AP-008 Node 之间禁止直接调用



禁止：



PlannerNode



↓



ToolNode



Node 之间只允许通过 AgentContext 共享数据。



\---



\## AP-009 Node 可插拔



新增或删除 Node 不影响 Runtime。



\---



\# 五、Context Principles（上下文原则）



\## AP-010 AgentContext 是唯一共享上下文



所有模块共享 AgentContext。



禁止共享全局变量。



\---



\## AP-011 AgentContext 不负责业务



Context 只是数据载体。



禁止在 Context 中编写业务逻辑。



\---



\## AP-012 Context 是模块之间唯一通信方式



禁止：



Planner



↓



Memory



直接调用。



统一通过 Context。



\---



\# 六、Planner Principles（规划器原则）



\## AP-013 Planner 永远返回 ExecutionPlan



Planner 的职责：



Goal



↓



ExecutionPlan



Planner 不负责执行。



\---



\## AP-014 Planner 不调用 Tool



Planner 负责规划。



Tool 负责执行。



职责分离。



\---



\## AP-015 Planner 不依赖 LLM



LLM 可以实现 Planner。



但 Planner 不依赖某个具体模型。



支持：



Rule Planner



LLM Planner



Workflow Planner



Hybrid Planner



\---



\# 七、Execution Principles（执行原则）



\## AP-016 ExecutionPlan 描述执行计划



ExecutionPlan 是计划。



不是执行器。



\---



\## AP-017 ExecutionPlan 不负责执行



ExecutionPlan 只描述：



目标



步骤



状态



执行由 Pipeline 完成。



\---



\## AP-018 PlanStep 表示最小执行单元



每个 Step 应具有明确职责。



避免复杂嵌套。



\---



\# 八、Module Principles（模块原则）



\## AP-019 模块独立演进



每个模块拥有独立职责。



例如：



Runtime



Planner



Memory



Tool



LLM



Reflection



Workflow



MCP



\---



\## AP-020 模块禁止循环依赖



模块之间只能单向依赖。



禁止形成循环引用。



\---



\## AP-021 模块遵循统一目录结构



推荐：



api



domain



application



infrastructure



config



\---



\# 九、Extension Principles（扩展原则）



\## AP-022 优先新增模块



新增能力：



优先新增模块。



避免修改已有模块。



\---



\## AP-023 优先新增 Node



新增执行能力：



优先新增 Node。



避免修改 Pipeline。



\---



\## AP-024 优先接口编程



Runtime 面向接口。



不面向实现。



例如：



Planner



Memory



ToolExecutor



\---



\# 十、Architecture Principles（架构原则）



\## AP-025 稳定依赖抽象



高层模块依赖接口。



低层模块实现接口。



遵循：



Dependency Inversion Principle（依赖倒置原则）



\---



\## AP-026 数据流保持单向



推荐：



Request



↓



Runtime



↓



Pipeline



↓



Node



↓



Context



↓



Result



禁止逆向调用。



\---



\## AP-027 能力优于实现



平台关注：



Planner



Memory



Tool



而不是：



DeepSeek



OpenAI



Qwen



实现可以替换。



能力保持稳定。



\---



\## AP-028 设计优先于编码



所有模块必须遵循：



Architecture



↓



Design



↓



API



↓



Implementation



禁止先编码后设计。



\---



\## AP-029 所有重要设计必须记录 ADR



任何影响架构的重要决策：



必须生成：



Architecture Decision Record（ADR）。



\---



\## AP-030 简单优先



在满足扩展性的前提下：



优先采用最简单设计。



避免过度设计。

AP-031：平台内部统一使用 Platform Action（平台动作）作为执行语言，业务能力通过 Action 参数表达，而不是新增平台动作类型。

例如：

ActionType：TOOL_CALL
Tool：query_cpu
Args：{server:"A"}

而不是：

ActionType：QUERY_CPU
ActionType：QUERY_MEMORY
ActionType：QUERY_DISK
ActionType：QUERY_NETWORK


AP-032：任何架构设计只解决当前阶段的问题，不提前设计未来能力；当新需求出现时，在保持架构原则不变的前提下逐步演进。

\---



\# 十一、总结（Summary）



Mini Enterprise Agent Platform 始终坚持：



Runtime 保持稳定。



能力通过 Node 扩展。



模块之间低耦合。



上下文统一共享。



设计优先于实现。



持续演进，而非持续重构。



