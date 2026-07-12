一、项目定位（Project Position）



Mini Enterprise Agent Platform 是一个采用 Modular Monolith（模块化单体） 架构实现的企业级 Agent 平台。



项目目标不是开发一个聊天机器人，而是从零设计并实现一个能够持续演进的 Agent Runtime（运行时）。



未来可支持：



LLM（大语言模型）

Tool Calling（工具调用）

Workflow（工作流）

Memory（记忆）

MCP（模型上下文协议）

Multi-Agent（多 Agent）

企业级扩展能力



整个系统遵循：



Runtime 稳定、能力可插拔、模块独立演进。



二、总体架构

&#x20;                   User

&#x20;                    │

&#x20;                    ▼

&#x20;             REST API（接口）

&#x20;                    │

&#x20;                    ▼

&#x20;             Runtime（运行时）

&#x20;                    │

&#x20;         Lifecycle（生命周期）

&#x20;                    │

&#x20;            Pipeline（执行流水线）

&#x20;                    │

&#x20;    ┌──────┬──────┬──────┬──────┐

&#x20;    ▼      ▼      ▼      ▼      ▼

&#x20;Planner   LLM    Tool   Memory Reflection

&#x20;    │

&#x20;    ▼

ExecutionPlan



所有能力都围绕 Runtime 工作。



Runtime 是平台唯一入口。



三、平台核心原则（Core Principles）

原则一



Runtime 永远保持稳定。



任何新增能力，不允许修改 Runtime 核心逻辑。



原则二



所有能力通过 PipelineNode 扩展。



Runtime 不直接调用：



Planner

Tool

Memory

LLM



Runtime 只调用 Pipeline。



原则三



所有模块都是独立模块。



例如：



planner

memory

tool

llm

workflow

trace

event



以后可以独立拆分。



原则四



模块之间禁止直接依赖。



例如：



Planner 不允许：



Planner



↓



Tool



而应该：



Planner



↓



ExecutionPlan



↓



Pipeline



↓



ToolNode

原则五



AgentContext 是唯一共享数据中心。



所有模块共享：



AgentContext



禁止：



Node 之间互相调用。



原则六



Pipeline 只负责调度。



Pipeline 不负责业务。



Pipeline 不理解：



CPU



服务器



邮件



它只执行：



PipelineNode。



原则七



Planner 永远输出 ExecutionPlan。



Planner 不负责执行。



Planner 不负责调用 Tool。



Planner 只负责：



Goal



↓



ExecutionPlan



原则八



所有业务能力都是 Node。



例如：



PlannerNode



LLMNode



ToolNode



MemoryNode



ReflectionNode



Runtime 永远不知道这些节点的业务。



原则九



所有模块遵循 DDD（领域驱动设计）。



统一采用：



api



domain



application（以后逐步引入）



infrastructure



config

原则十



设计优先于实现。



每个模块开发流程：



Architecture



↓



Decision



↓



API



↓



Code

四、模块职责

Runtime



负责：



生命周期管理



Pipeline 调度



异常处理



执行入口



禁止：



业务。



Planner



负责：



Goal



↓



ExecutionPlan



LLM



负责：



模型调用。



不知道 Tool。



Tool



负责：



执行工具。



不知道 Planner。



Memory



负责：



管理长期记忆。



不知道 Runtime。



Reflection



负责：



执行结束后的反思。



Event



负责：



事件广播。



Trace



负责：



链路记录。



五、数据流



整个系统只有这一条主数据流。



Request



↓



Runtime



↓



Lifecycle



↓



Pipeline



↓



Planner



↓



ExecutionPlan



↓



LLM



↓



Tool



↓



Memory



↓



Result



以后任何设计都不能破坏这条链。



六、模块通信原则



统一采用：



AgentContext



进行数据交换。



禁止：



Planner



↓



Tool



直接调用。



禁止：



Memory



↓



Planner



直接调用。



所有模块：



只操作 Context。



七、版本演进路线

V1



Runtime



↓



V2



Lifecycle



↓



V3



Planner



↓



V4



LLM



↓



V5



Tool Registry



↓



V6



Memory



↓



V7



Reflection



↓



V8



MCP



↓



V9



Enterprise Capability

八、最终目标



最终平台应具备：



可插拔能力

企业级扩展

多模型支持

多工具支持

工作流编排

长期记忆

多 Agent 协作

企业监控

可观测性

高可维护性

