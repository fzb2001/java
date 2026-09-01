# 03 - Tool Registry（工具注册中心）

> Mini Agent Runtime - Tool Registry Design

---

# 1. 模块定位

Tool Registry（工具注册中心）是 Agent Runtime（Agent 运行时）的**能力管理中心**。

它不负责任务规划，也不负责具体工具执行。

它主要负责：

* 管理 Capability（能力域）
* 管理 Capability 下的 Tool（具体工具）
* 保存 Capability Metadata（能力元数据）
* 保存 Tool Metadata（工具元数据）
* 根据 Action（动作）筛选相关 Capability
* 向 LLM（大语言模型）提供能力描述
* 根据 LLM 的选择定位具体 Tool

核心目标：

> 让 Agent 能够从系统提供的能力中，找到完成当前任务所需要的能力，并进一步选择具体的执行工具。

---

# 2. 为什么需要 Tool Registry

如果 Pipeline（执行流水线）直接依赖具体 Tool：

```text
Pipeline
    ↓
SNMP Tool
    ↓
HTTP Tool
    ↓
MQTT Tool
```

随着系统不断增加工具，Pipeline 会逐渐出现大量硬编码判断：

```text
if action == xxx
    use SNMP

if action == xxx
    use HTTP
```

最终导致：

* Runtime 与具体工具强耦合
* 增加 Tool 需要修改 Pipeline
* 工具数量增加后难以维护
* LLM 无法动态发现系统能力

因此需要引入 Tool Registry：

```text
Pipeline
    ↓
Action
    ↓
Tool Registry
    ↓
Capability
    ↓
Tool
```

Pipeline 不需要知道系统中具体有哪些 Tool。

---

# 3. 核心设计思想

Tool Registry 不是简单的：

```text
Map<String, Tool>
```

而是一个两级能力管理结构：

```text
Tool Registry
│
├── Capability A
│      ├── Tool A1
│      ├── Tool A2
│      └── Tool A3
│
├── Capability B
│      ├── Tool B1
│      └── Tool B2
│
└── Capability C
       ├── Tool C1
       └── Tool C2
```

其中：

### Capability

描述：

> 系统具备什么类型的能力。

### Tool

描述：

> 这个能力具体通过什么方式实现。

因此：

```text
Capability
    ↓
描述“能做什么”

Tool
    ↓
描述“具体怎么做”
```

---

# 4. Capability（能力域）

Capability 是 Tool Registry 的一级管理对象。

例如：

```text
Device Capability
设备访问能力

Database Capability
数据库访问能力

Alarm Capability
告警处理能力

Analysis Capability
数据分析能力
```

Capability 本身必须拥有独立的 Metadata。

因为 LLM 首先需要判断：

> 当前任务是否需要这一类能力。

---

## 4.1 Capability Metadata

Capability Metadata 至少包含：

```text
capabilityId
name
description
type
tools
```

### capabilityId

能力唯一标识。

例如：

```text
device
database
alarm
analysis
```

---

### name

能力名称。

例如：

```text
设备数据访问
```

---

### description

能力描述。

用于告诉 LLM：

> 这个能力能够解决什么问题。

例如：

```text
查询和获取工业设备运行状态、实时指标以及历史数据。
```

---

### type

能力类型。

用于对能力进行分类和匹配。

---

### tools

该 Capability 下所有 Tool 的集合。

例如：

```text
Device Capability

tools:

SNMP Tool
Modbus Tool
OPC UA Tool
HTTP Tool
```

---

# 5. Tool（工具）

Tool 是 Capability 的具体执行能力。

例如：

```text
Device Capability

├── SNMP Tool
├── Modbus Tool
├── OPC UA Tool
└── HTTP Tool
```

不同 Tool 可以使用不同技术实现同一种能力。

例如：

```text
QUERY_DEVICE_STATUS
        ↓
Device Capability
        ↓
SNMP / Modbus / OPC UA / HTTP
```

因此：

> Action 表达“我要完成什么”，Capability 表达“我要使用哪一类能力”，Tool 表达“具体通过什么方式完成”。

---

# 6. Tool Metadata（工具元数据）

Tool 必须拥有自己的 Metadata。

Tool Metadata 用于向 LLM 描述具体工具。

至少包含：

```text
toolId
name
type
description
inputSchema
outputSchema
permission
```

---

## 6.1 toolId

Tool 的唯一标识。

例如：

```text
snmp-query
```

---

## 6.2 name

工具名称。

例如：

```text
SNMP Device Query
```

---

## 6.3 type

工具类型。

用于描述工具所属类型。

---

## 6.4 description

工具作用描述。

例如：

```text
通过 SNMP 协议查询设备实时运行指标。
```

LLM 根据这个描述理解工具适合什么场景。

---

## 6.5 inputSchema

Input Schema（输入结构）描述调用 Tool 所需要的参数。

例如：

```text
deviceId
metric
```

进一步可以描述：

```text
deviceId
String
required

metric
String
required
```

目的：

让 LLM 知道调用工具时需要提供什么参数。

---

## 6.6 outputSchema

Output Schema（输出结构）描述 Tool 执行后返回的数据。

例如：

```text
DeviceMetric

temperature
pressure
status
```

LLM 可以根据返回结构判断：

* 是否得到了需要的数据
* 是否可以继续下一步
* 是否需要重新选择执行方式

---

## 6.7 permission

Permission（权限）描述当前 Tool 所需要的执行权限。

例如：

```text
DEVICE_READ
DEVICE_CONTROL
DATABASE_READ
```

权限属于 Tool 的安全约束信息。

Tool Registry 保存权限信息，但不负责建立完整的权限管理系统。

---

# 7. Tool Registry 的核心流程

Tool Registry 的核心流程采用：

> **先选择 Capability，再选择 Tool。**

整体流程：

```text
Action
   ↓
Tool Registry
   ↓
筛选相关 Capability
   ↓
提供 Capability Metadata
   ↓
LLM 选择 Capability
   ↓
进入指定 Capability
   ↓
提供该 Capability 下的 Tool Metadata
   ↓
LLM 选择 Tool
   ↓
Tool Registry 定位 Tool
   ↓
Pipeline 执行 Tool
```

---

# 8. Capability Selection（能力选择）

假设 Planner 产生：

```text
Action:

QUERY_DEVICE_STATUS
```

Tool Registry 中存在：

```text
Device Capability
Database Capability
Alarm Capability
Analysis Capability
```

Registry 首先进行能力匹配：

```text
QUERY_DEVICE_STATUS
        ↓
Capability Matching
        ↓
Device Capability
```

然后将相关 Capability Metadata 提供给 LLM。

LLM 判断：

```text
需要 Device Capability
```

---

# 9. Tool Selection（工具选择）

进入：

```text
Device Capability
```

其中存在：

```text
SNMP Tool
Modbus Tool
OPC UA Tool
HTTP Tool
```

Tool Registry 将这些 Tool 的 Metadata 提供给 LLM。

LLM 根据：

* 当前任务
* AgentContext（Agent 运行上下文）
* ExecutionPlan（执行计划）
* 当前 Step
* Tool Metadata

选择：

```text
OPC UA Tool
```

---

# 10. Tool Execution（工具执行）

LLM 选择 Tool 后，不负责直接执行 Java Tool 对象。

正确流程：

```text
LLM
 ↓
Tool Selection
 ↓
Tool ID
 ↓
Tool Registry
 ↓
找到 Tool 实例
 ↓
Pipeline
 ↓
Tool.execute()
```

因此三个模块职责不同：

```text
Tool Registry
管理和定位能力

LLM
进行动态选择

Pipeline
负责执行
```

---

# 11. Tool Failure（工具失败）

Tool 执行失败时：

```text
Tool
 ↓
Execution Result
 ↓
Pipeline
 ↓
AgentContext
```

失败信息进入 AgentContext。

例如：

```text
SNMP Tool
执行失败

原因：
连接超时
```

Pipeline 可以按照 RetryPolicy（重试策略）进行有限次数重试。

如果仍然失败：

```text
Execution Result
 ↓
AgentContext
 ↓
LLM
```

LLM 根据新的执行上下文重新判断：

```text
继续使用当前 Tool

或者

选择其他 Tool
```

例如：

```text
SNMP Tool
   ↓
失败
   ↓
LLM
   ↓
HTTP Tool
```

Tool Registry 不负责决定是否更换 Tool。

---

# 12. Tool Registry 的职责边界

## Tool Registry 负责

```text
✓ Capability 管理

✓ Tool 管理

✓ Capability Metadata 管理

✓ Tool Metadata 管理

✓ Capability 匹配

✓ Tool 定位

✓ Tool 注册

✓ Tool 生命周期相关管理
```

---

## Tool Registry 不负责

```text
✗ Planner

✗ ExecutionPlan 创建

✗ Pipeline 执行流程

✗ LLM 决策

✗ Tool 具体执行

✗ Reflection 判断

✗ 业务结果分析
```

---

# 13. Tool Registration（工具注册）

V1（第一版本）采用：

> **开发人员手工定义和注册。**

原因：

接口工具的：

* 能力
* 参数
* 返回值
* 适用场景
* 权限
* 实现方式

最开始由开发人员最清楚。

因此 V1 不设计自动发现。

注册过程：

```text
开发人员
   ↓
定义 Capability
   ↓
定义 Tool
   ↓
定义 Metadata
   ↓
注册到 Tool Registry
```

---

# 14. 后续演进

当前版本只支持：

```text
Developer Registration
开发人员注册
```

未来可以扩展：

```text
Tool Registry
      ↑
      │
 ┌────┼─────────────┐
 │    │             │
开发者 自动发现    MCP
注册   Discovery   Registration
```

也就是说：

> 当前采用手工注册，但 Registry 的接口设计不能限制未来的自动发现。

---

# 15. 完整架构

```text
                         User
                           ↓
                        Runtime
                           ↓
                        Planner
                           ↓
                    ExecutionPlan
                           ↓
                         PlanStep
                           ↓
                         Action
                           ↓
                    Tool Registry
                           ↓
                  Capability Selection
                           ↓
                    Capability
                           ↓
                     Tool Selection
                           ↓
                         Tool
                           ↓
                       Pipeline
                           ↓
                       Result
                           ↓
                    AgentContext
                           ↓
                    下一步 / 重新决策
```

---

# 16. 核心架构原则

### 原则一：两级能力模型

```text
Capability
    ↓
Tool
```

Capability 描述能力域，Tool 描述具体实现。

---

### 原则二：LLM负责选择，不负责管理

LLM 可以：

```text
选择 Capability
选择 Tool
```

但 Tool Registry 负责：

```text
管理
筛选
定位
```

---

### 原则三：Pipeline负责执行

Tool Registry 不执行 Tool。

Pipeline 获取最终选择结果后负责执行。

---

### 原则四：开发人员定义优先

V1 使用显式注册。

不要为了自动化而过早引入自动发现。

---

### 原则五：架构允许未来演进

当前：

```text
手工注册
```

未来：

```text
自动发现
+
MCP
+
远程 Tool
```

都可以接入 Tool Registry。

---

# 17. V1 实现范围

本阶段只实现：

```text
Capability

CapabilityMetadata

Tool

ToolMetadata

ToolRegistry

Tool Registration

Capability Matching

Tool Resolution
```

暂时不实现：

```text
MCP

自动发现

分布式 Tool Registry

Tool Marketplace
工具市场

复杂权限中心

Tool 计费

Tool 成本调度
```

---

# 18. 本章最终模型

```text
                 Tool Registry
                       │
             ┌─────────┴─────────┐
             ↓                   ↓
        Capability A        Capability B
             │                   │
       ┌─────┼─────┐         ┌───┴───┐
       ↓     ↓     ↓         ↓       ↓
     Tool   Tool  Tool      Tool    Tool
       │     │     │         │       │
       └─────┴─────┘         └───────┘
             │
             ↓
          Metadata
             │
             ↓
            LLM
             │
       Capability选择
             │
             ↓
          Tool选择
             │
             ↓
          Pipeline
             │
             ↓
          Execute
```

**Tool Registry 的核心不是“保存工具”，而是建立 Agent 与系统能力之间的桥梁。**

---

# 19. 一句话总结

> **Tool Registry 是 Agent Runtime 的能力管理中心，通过 Capability → Tool 两级模型管理系统能力，并为 LLM 提供可理解、可选择的能力描述，最终由 Pipeline 执行被选择的 Tool。**
