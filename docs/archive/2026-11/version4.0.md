\# Version 4.0 - Mini Enterprise Agent Platform 架构重构（Architecture Refactor）



\## 背景（Background）



当前项目已经完成：



\* 基础 Spring Boot 工程

\* 前后端联调

\* Agent 定义（Agent）

\* AgentContext

\* Runtime

\* Pipeline

\* PipelineNode

\* ExecutorNode



项目能够正常运行。



但是随着后续加入：



\* Planner（规划器）

\* Memory（记忆）

\* Tool Registry（工具注册中心）

\* LLM（大语言模型）

\* Reflection（反思）

\* Workflow（工作流）

\* MCP（Model Context Protocol，模型上下文协议）

\* Event（事件）

\* Trace（链路追踪）



目前目录开始出现：



\* Runtime 下职责混乱

\* 模块边界不清晰

\* Controller、Service、Core 混合

\* Pipeline 与 Runtime 耦合越来越高



因此，本次开发目标不是增加新功能，而是进行一次 \*\*企业级架构重构（Architecture Refactor）\*\*。



整个系统未来定位为：



> \*\*Mini Enterprise Agent Platform（企业级 Agent 平台）\*\*



采用：



> \*\*Modular Monolith（模块化单体）\*\*



而不是微服务。



\---



\# 一、本次重构目标



本次仅进行：



\*\*架构整理（Architecture Refactor）\*\*



禁止：



\* 修改业务逻辑

\* 新增业务功能

\* 新增 AI 能力

\* 接入 LLM

\* 修改接口行为



要求：



项目启动方式保持一致。



所有已有接口继续可用。



Pipeline 能正常运行。



\---



\# 二、整体目录调整



请按照以下目录重新组织代码。



```text

src/main/java



common（公共模块）



system（系统管理模块）



agent（Agent模块）



runtime（运行时模块）



planner（规划器模块，预留）



memory（记忆模块，预留）



tool（工具模块，预留）



llm（大语言模型模块，预留）



reflection（反思模块，预留）



workflow（工作流模块，预留）



event（事件模块，预留）



trace（链路追踪模块，预留）



mcp（Model Context Protocol 模块，预留）

```



其中：



planner



memory



tool



llm



reflection



workflow



event



trace



mcp



目前可以为空目录（或仅保留 package-info），作为后续课程预留。



\---



\# 三、Runtime 模块重构



Runtime 不再作为一个普通包。



而是作为：



一个完整子系统（Subsystem）。



调整为：



```text

runtime

│

├── api（接口层）

│     ├── controller（控制器）

│     │      RuntimeController

│     │

│     ├── dto（请求对象）

│     │

│     └── vo（返回对象）

│

├── core（运行时核心）

│     ├── AgentRuntime（接口）

│     ├── DefaultAgentRuntime（默认实现）

│     ├── RuntimeLifecycle（生命周期，预留）

│     └── RuntimeResult

│

├── executor（执行器）

│     └── AgentExecutor

│

├── pipeline（执行流水线）

│     ├── Pipeline（接口）

│     ├── DefaultPipeline（默认实现）

│     ├── PipelineNode（节点接口）

│     ├── config（流水线配置）

│     └── node（节点）

│             ExecutorNode

│

└── config（Runtime配置）

```



\---



\# 四、Agent 模块重构



Agent 不属于 Entity。



Agent 属于：



领域模型（Domain Model）。



调整为：



```text

agent

│

├── api（接口层）

│

├── domain（领域层）

│     ├── Agent

│     ├── AgentDefinition（如暂时未使用，可预留）

│     ├── AgentContext

│     └── AgentLoader（加载器接口，预留）

│

├── repository（仓储层，预留）

│

├── service（配置管理）

│

└── config

```



注意：



SystemUser



继续保留：



system/domain/entity



不要迁移。



\---



\# 五、System 模块整理



所有系统管理功能放入：



```text

system

```



例如：



```text

system



api



service



mapper



domain



config

```



数据库实体：



统一放：



```text

system/domain/entity

```



不要继续放在项目根目录。



\---



\# 六、命名规范调整（Naming Convention）



请将所有：



```text

XXXImpl

```



逐步调整为：



```text

DefaultXXX

```



例如：



```text

AgentRuntimeImpl



↓



DefaultAgentRuntime

```



原因：



Impl 无法体现实现方式。



Default 更符合企业命名规范。



未来方便扩展：



```text

DefaultAgentRuntime



GraphAgentRuntime



DistributedAgentRuntime

```



接口保持：



```text

AgentRuntime

```



\---



\# 七、Pipeline 保持稳定



当前 Pipeline 已完成。



不要修改设计。



保持：



```text

Runtime



↓



Pipeline



↓



PipelineNode



↓



ExecutorNode

```



不要新增：



PlannerNode



MemoryNode



LLMNode



ToolNode



ReflectionNode



全部保留到后续课程。



\---



\# 八、公共模块整理（Common）



公共能力统一进入：



```text

common

```



例如：



```text

common



config（公共配置）



constant（常量）



enums（枚举）



exception（异常）



response（统一返回）



util（工具类）

```



避免：



Runtime



System



Agent



重复维护公共代码。



\---



\# 九、设计原则（Design Principles）



整个项目必须遵循以下原则：



\## 1.



按模块组织（Module First）。



不要按：



Controller



Service



Mapper



进行整个项目划分。



每个模块拥有自己的：



API



Core



Config



Model



等子目录。



\---



\## 2.



Runtime 是平台核心。



Runtime 不直接依赖：



Planner



Memory



Tool



LLM



而是：



通过：



PipelineNode



进行扩展。



\---



\## 3.



Agent 是领域模型（Domain Model）。



不是数据库实体（Entity）。



\---



\## 4.



Pipeline 是唯一执行入口。



所有未来能力：



Planner



Memory



LLM



Reflection



都将实现：



PipelineNode。



\---



\## 5.



AgentContext 是所有模块共享的数据中心。



禁止：



Node 之间直接调用。



所有数据交换：



统一通过：



AgentContext。



\---



\## 6.



Runtime 应保持稳定。



未来新增功能：



优先新增模块。



不要修改 Runtime 核心代码。



\---



\# 十、本次验收标准（Acceptance Criteria）



完成后应满足：



✓ 项目可以正常启动



✓ 所有已有接口继续可用



✓ Runtime 完成模块化拆分



✓ Agent 完成领域化拆分



✓ System 完成模块化整理



✓ Pipeline 保持稳定



✓ Impl 命名完成优化



✓ 项目目录符合模块化单体架构



✓ 为后续 Planner、Memory、Tool、LLM 等模块预留扩展空间



本次重构结束后，项目应具备长期演进为企业级 Agent 平台的架构基础，而无需再次进行大规模目录调整。



