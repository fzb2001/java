# Mini Agent Runtime Architecture Principles

Version: 1.1

Status: Architecture Stable


---

# 0. 文档目的


本文档定义 Mini Agent Runtime 的核心架构原则。


目标：

保证系统长期演进过程中：

- 模块职责清晰
- 边界稳定
- 避免过度耦合


所有后续模块设计：

必须遵守本文档原则。


---

# AP-001 Runtime 是协调中心，而不是执行中心


## Principle


Runtime负责：

- 生命周期管理
- 模块调度
- 状态协调
- 事件管理


Runtime不负责：

- 业务逻辑
- Tool执行
- 任务规划


---

# AP-002 Runtime 不理解业务


Runtime不知道：


服务器监控

订单处理

数据分析



Runtime只知道：


任务

状态

事件

能力



业务由：

Action

Tool

完成。


---

# AP-003 模块之间通过明确边界通信


禁止：

模块直接访问其他模块内部。


例如：

错误：


Pipeline

直接修改

Planner内部状态



正确：


Pipeline

↓

AgentContext

↓

EventBus



---

# AP-004 EventBus负责事件传播


EventBus职责：

- 发布事件
- 订阅事件
- 解耦模块


例如：


PlanStepStartedEvent

PlanStepCompletedEvent

ExecutionPlanCompletedEvent



EventBus不负责：

业务处理。


---

# AP-005 Agent生命周期与任务生命周期分离


系统存在多个状态。


## Lifecycle State


描述：

Agent运行生命周期。


例如：


CREATED

RUNNING

FINISHED

FAILED



属于：

Runtime。


---

## Execution State


描述：

任务执行状态。


例如：


PENDING

RUNNING

SUCCESS

FAILED



属于：

ExecutionPlan。


---

## Step State


描述：

单个步骤状态。


属于：

PlanStep。


---

# AP-006 Conversation Context 与 Runtime Context 分离


## Principle


对话历史和任务执行状态不是同一种数据。


ConversationContext负责：

- Session
- Message History
- 用户交流记录


AgentContext负责：

- 当前任务执行
- ExecutionPlan
- RuntimeData
- ExecutionHistory


二者生命周期不同。


---

# AP-007 AgentContext 是运行状态空间


AgentContext 是一次 Agent 执行过程中的共享上下文。


结构：


AgentContext

├── executionPlan（ExecutionPlan）

├── runtimeData（RuntimeData）

├── executionHistory（ExecutionHistory）

├── state（State）

└── metadata 字段（conversationId / userId / traceId / source / variables）



AgentContext不是：

- 数据库
- Memory
- Conversation存储


---

# AP-008 一个 AgentContext 对应一个 ExecutionPlan


## Principle


V1阶段：


One Context

    |

    |

One ExecutionPlan



原因：

保持执行边界。


复杂任务：

未来通过：

- Multi Agent
- Child AgentContext

解决。


---

# AP-009 Planner负责规划，不负责执行


Planner职责：

输入：


Agent 定义

AgentContext（UserInput / Metadata）



输出：


ExecutionPlan



Planner不调用业务能力。


---

# AP-010 ExecutionPlan 是执行核心对象


ExecutionPlan描述：

- 任务目标
- 执行步骤
- 当前状态
- 执行结果


生命周期：



Planner创建

↓

Pipeline执行

↓

状态更新

↓

Reflection分析

↓

完成



Planner是创建者。


不是所有者。


---

# AP-011 Pipeline负责执行编排


Pipeline职责：



读取ExecutionPlan

↓

执行PlanStep

↓

调用Action

↓

更新Context



Pipeline不负责：

- 任务拆分
- 业务判断
- Tool实现


---

# AP-012 Context负责数据共享，Event负责状态通知


## Principle


模块通信分为两类。


数据：

通过：


AgentContext



状态变化：

通过：


EventBus



禁止：

所有信息全部塞入Context。


---

# AP-013 PlanStep是最小执行单位


PlanStep描述：

一个具体执行步骤。


包含：

- stepId
- name
- description
- action
- inputMapping
- outputKey
- status
- result
- errorMessage


Pipeline围绕PlanStep执行。


---

# AP-014 Action负责能力抽象


Action描述：

需要完成什么。


例如：


QUERY_DEVICE

ANALYZE_DATA

GENERATE_REPORT



Action不关心：

具体实现。


---

# AP-015 Tool负责提供具体能力


Tool提供：

实际执行能力。


例如：

- Database
- HTTP
- SNMP
- MQTT
- File


关系：


Action

↓

ToolRegistry

↓

Tool



---

# AP-016 ExecutionPlan不绑定Tool


错误：


PlanStep

绑定

SNMPTool



正确：


PlanStep

描述目标

Action

选择能力

ToolRegistry

提供实现



原因：

支持动态替换。


---

# AP-017 RuntimeData负责步骤间数据流转


RuntimeData保存：

执行过程中的业务数据。


例如：


serverMetric

analysisResult

report



数据流：



Step1

↓

RuntimeData

↓

Step2



---

# AP-018 RuntimeData 与 ExecutionHistory 分离


RuntimeData：

保存：

业务结果。


例如：


CPU=95%



ExecutionHistory：

保存：

执行轨迹。


例如：


调用SNMP

耗时200ms

成功



二者职责不同。


---

# AP-019 AgentContext不是长期存储


AgentContext：

属于运行状态。


生命周期：


Create

↓

Execute

↓

Complete



长期数据进入：

- Database
- Memory
- Persistence Layer


---

# AP-020 LLM不是系统核心控制器


LLM负责：

- 理解
- 推理
- 生成


但是：

系统流程由：

Runtime

Pipeline

控制。


禁止：

LLM直接控制整个系统。


---

# AP-021 Tool调用必须经过管理层


禁止：

LLM直接调用：


Database

API



正确：


LLM

↓

Action

↓

ToolRegistry

↓

Tool



---

# AP-022 能力必须可扩展


新增能力：

不能修改Runtime。


例如：

新增：


MQTT Tool

SNMP Tool



只需要：

注册能力。


---

# AP-023 优先设计边界，再设计实现


设计顺序：



职责

↓

接口

↓

数据模型

↓

实现



避免：

代码驱动架构。


---

# AP-024 保持Version演进


系统通过版本演进。


例如：


V1:


单Agent

线性Pipeline



V2:


Memory

Reflection

Persistence



V3:


Multi-Agent

Workflow



---

# AP-025 避免过早复杂化


当前阶段：

优先：

- 清晰边界
- 可运行
- 可扩展


不提前引入：

- 分布式调度
- DAG Workflow
- Agent Mesh


---

# AP-026 Runtime执行流程统一


标准流程：



Request

↓

Runtime

↓

Create AgentContext

↓

Lifecycle (start)

↓

Pipeline

↓

PlannerNode（Planner 生成 ExecutionPlan）

↓

ExecutorNode（执行 PlanStep）

↓

Tool（经 ToolRegistry 解析）

↓

Update Context

↓

Lifecycle (finish / failed)

↓

Response



---

# AP-027 Creator 与 Owner 分离


创建对象的模块：

不一定拥有对象生命周期。


例如：


Planner：

创建ExecutionPlan。


但是：

Runtime管理生命周期。


---

# AP-028 状态变化必须可观察


重要状态变化：

必须产生事件。


例如：


PlanStepStarted

PlanStepCompleted

ExecutionPlanCompleted



支持：

- Monitoring
- Debug
- Reflection


---

# AP-029 Agent系统必须支持失败恢复


执行失败：

不能直接结束。


流程：



Retry

↓

Reflection

↓

RePlan



---

# AP-030 Runtime设计面向企业演进


架构需要支持：


未来：

- Memory
- MCP
- Multi-Agent
- Workflow
- Observability


---

# AP-031 Planner支持多种规划模式


Planner支持：


## Template Planning


固定任务模板。


## LLM Planning


动态任务推理。


二者共存。


---

# AP-032 Pipeline支持执行模型演进


当前：


Linear Pipeline



未来：


DAG Workflow



---

# AP-033 Action 与 Tool 分离


Action:

业务能力。


Tool:

技术实现。


避免：

业务逻辑绑定基础设施。


---

# AP-034 Context必须保持最小化


Context只保存：

运行必须数据。


禁止：

成为万能对象。


---

# AP-035 架构文档优先


任何重大设计：

必须先形成：

- Design Document
- ADR


再进入代码实现。


---

# AP-036 Conversation Context 属于独立领域


Conversation：

属于：

交互领域。


Runtime：

属于：

执行领域。


二者通过：

Request连接。


---

# AP-037 ExecutionHistory 是系统记忆来源之一


ExecutionHistory用于：

- Reflection
- Monitoring
- Debug


未来可以进入：

长期经验学习。


---

# AP-038 RuntimeData未来支持Schema


V1:


Map<String,Object>



未来：


DataObject

Schema

Validation



---

# Summary


Mini Agent Runtime核心原则：


1. Runtime负责协调。

2. Planner负责规划。

3. ExecutionPlan描述任务。

4. Pipeline负责执行。

5. Action抽象能力。

6. Tool提供能力。

7. AgentContext保存运行状态。

8. Conversation保存交流历史。

9. EventBus负责事件通信。

10. 文档驱动架构演进。