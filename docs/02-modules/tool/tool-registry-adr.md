# 03 - Tool Registry ADR

> Mini Agent Runtime - Architecture Decision Record

---

# ADR-001：采用 Capability → Tool 两级能力模型

## Status

Accepted（已接受）

## Context

系统中的 Tool（工具）数量会随着 Agent 能力不断增加。

如果 Tool Registry（工具注册中心）直接以单个 Tool 作为一级管理对象：

```text
Tool Registry
├── SNMP Tool
├── HTTP Tool
├── Modbus Tool
├── MySQL Tool
├── MQTT Tool
└── ...
```

随着工具数量增加，LLM（大语言模型）需要面对越来越大的工具选择空间。

同时，不同 Tool 可能实际上属于同一种能力。

例如：

```text
Device Capability（设备能力）

├── SNMP Tool
├── Modbus Tool
├── OPC UA Tool
└── HTTP Tool
```

这些 Tool 的具体实现方式不同，但都可以用于完成设备数据访问。

因此需要在 Tool 和 Registry 之间增加一个能力层。

## Decision

采用：

```text
Capability
    ↓
Tool
```

两级能力模型。

Tool Registry 一级管理 Capability。

Capability 内部管理属于自己的 Tool 集合。

```text
Tool Registry
│
├── Device Capability
│      ├── SNMP Tool
│      ├── Modbus Tool
│      └── OPC UA Tool
│
├── Database Capability
│      ├── MySQL Tool
│      └── Redis Tool
│
└── Alarm Capability
       ├── Query Alarm Tool
       └── Handle Alarm Tool
```

## Consequences

### Positive

* 降低 LLM 的选择空间
* 能够对能力进行统一描述
* 同一种能力可以拥有多个不同实现
* Tool Registry 不需要直接承担全部 Tool 的决策逻辑
* 后续增加 Tool 不需要改变 Capability 模型

### Negative

* 增加了一层抽象
* 需要维护 Capability 与 Tool 的关系
* 开发人员需要合理划分 Capability

---

# ADR-002：Capability 必须拥有独立 Metadata

## Status

Accepted（已接受）

## Context

Capability 不是简单的 Tool 分组。

LLM 首先需要理解：

> 这一类能力能够解决什么问题。

例如：

```text
Device Capability

name:
设备数据访问

description:
查询和获取工业设备运行状态、实时指标以及历史数据。
```

如果 Capability 没有自己的 Metadata（元数据），LLM 就只能直接理解 Tool。

这样会失去能力域这一层的抽象价值。

## Decision

Capability 必须拥有独立的 Capability Metadata。

核心结构：

```text
Capability
├── capabilityId
├── name
├── description
├── type
└── tools
```

Capability Metadata 用于描述：

> “这个能力域能做什么。”

Tool Metadata 用于描述：

> “具体 Tool 怎么完成这个能力。”

## Consequences

Capability 和 Tool 的职责更加清晰：

```text
Capability
    ↓
能做什么

Tool
    ↓
怎么做
```

---

# ADR-003：采用“先选择 Capability，再选择 Tool”的两阶段选择机制

## Status

Accepted（已接受）

## Context

Agent 需要使用系统中的能力完成任务。

如果直接：

```text
500 Tools
   ↓
LLM
   ↓
选择一个 Tool
```

会导致工具选择空间过大。

同时，LLM 实际上首先需要解决的是：

> 当前任务需要哪一种能力？

而不是立即决定：

> 应该使用哪个具体实现？

## Decision

采用两阶段选择：

```text
第一阶段：

Action
  ↓
Tool Registry
  ↓
Capability
  ↓
LLM选择Capability
```

第二阶段：

```text
已选择Capability
  ↓
Capability中的Tool集合
  ↓
LLM选择Tool
```

最终：

```text
Capability
   ↓
Tool
   ↓
Pipeline
   ↓
Execute
```

## Example

用户：

```text
查询3号冷机当前状态
```

Planner（规划器）产生：

```text
Action:
QUERY_CHILLER_STATUS
```

第一阶段：

```text
Action
 ↓
Device Capability
```

第二阶段：

```text
Device Capability
├── SNMP Tool
├── Modbus Tool
├── OPC UA Tool
└── HTTP Tool

        ↓

LLM选择

        ↓

OPC UA Tool
```

然后交给 Pipeline 执行。

## Consequences

### Positive

* 降低单次 Tool Selection 的复杂度
* Capability 可以形成稳定的能力边界
* 不同实现可以在同一个 Capability 下竞争
* 更适合未来大型 Agent 系统

### Negative

* 增加一次决策过程
* Capability 划分不合理会影响选择效果

---

# ADR-004：LLM 负责动态选择，Tool Registry 不负责最终决策

## Status

Accepted（已接受）

## Context

Tool Registry 负责管理能力。

如果 Registry 自己决定：

```text
QUERY_DEVICE_STATUS
        ↓
SNMP Tool
```

那么 Registry 就开始承担业务决策。

这会导致 Tool Registry 与 Planner、LLM 等模块职责混乱。

另一方面，Tool Registry 又不能完全把所有 Tool 无差别交给 LLM。

因此需要明确：

> Registry 负责提供候选能力，LLM 负责最终选择。

## Decision

采用：

```text
Tool Registry
    ↓
能力匹配
    ↓
候选 Capability
    ↓
LLM
    ↓
选择 Capability
```

以及：

```text
Capability
    ↓
候选 Tool
    ↓
LLM
    ↓
选择 Tool
```

Tool Registry 不负责最终智能决策。

## Consequences

形成明确职责边界：

```text
Tool Registry
管理能力

LLM
做选择

Pipeline
做执行
```

---

# ADR-005：Tool Registry 只向 LLM 提供 Metadata，不直接暴露 Tool 实例

## Status

Accepted（已接受）

## Context

Tool 是 Runtime 中真正执行能力的对象。

例如：

```text
SnmpQueryTool
```

它属于 Java Runtime 对象。

LLM 并不需要理解 Java 对象本身。

LLM 需要的是：

```text
Tool Name
Description
Input Schema
Output Schema
Permission
Capability
```

因此需要将：

```text
Tool
```

和：

```text
Tool Metadata
```

分离。

## Decision

LLM 只接收：

```text
Capability Metadata
+
Tool Metadata
```

不直接接收 Tool Java 实例。

流程：

```text
Tool Registry
      ↓
Metadata
      ↓
LLM
      ↓
Tool Selection
      ↓
Tool ID
      ↓
Tool Registry
      ↓
Tool Instance
      ↓
Pipeline
      ↓
execute()
```

## Consequences

### Positive

* LLM 与 Java 实现解耦
* Tool 可以更换实现而不影响 LLM
* Metadata 可以独立进行序列化和传输
* 后续可以支持远程 Tool

### Negative

* 需要维护 Metadata 与 Tool 实例之间的映射

---

# ADR-006：V1 采用开发人员手工注册 Tool

## Status

Accepted（已接受）

## Context

Tool 的能力边界、输入参数、输出数据、适用场景和权限等信息，在系统初期主要由开发人员掌握。

如果一开始就实现自动发现：

```text
扫描代码
 ↓
自动发现Tool
 ↓
自动判断Capability
 ↓
自动生成Metadata
```

会引入大量目前并不必要的复杂性。

尤其是：

* 如何判断 Tool 的真实能力
* 如何划分 Capability
* 如何判断参数含义
* 如何判断 Tool 的适用场景
* 如何确定权限

这些问题在当前 Mini Agent Runtime 阶段没有必要提前解决。

## Decision

V1 使用：

```text
Developer Registration
开发人员手工注册
```

开发人员负责：

```text
定义 Capability
定义 Tool
定义 Metadata
注册到 Tool Registry
```

## Consequences

### Positive

* 简单
* 可控
* 能力描述准确
* 容易实现
* 适合当前 Mini Runtime

### Negative

* 需要人工维护
* Tool 数量很大时维护成本增加

---

# ADR-007：Tool Registry 的注册机制必须允许未来自动发现

## Status

Accepted（已接受）

## Context

V1 虽然采用手工注册，但未来企业级 Agent 可能需要：

```text
Auto Discovery
自动发现

MCP
Model Context Protocol（模型上下文协议）

Remote Tool
远程工具
```

如果 V1 的设计直接把：

```text
Tool Registration
```

写死成：

```text
DeveloperRegistration
```

未来升级会比较困难。

## Decision

当前实现使用开发人员注册，但 Registry 的抽象定义为：

```text
Tool Registration
```

而不是：

```text
Manual Registration
```

未来允许扩展：

```text
                    Tool Registry
                         ↑
          ┌──────────────┼──────────────┐
          │              │              │
      Developer      Auto Discovery     MCP
      Registration
```

## Consequences

V1 保持简单，同时为未来扩展保留入口。

---

# ADR-008：Tool 执行失败后，由 LLM 根据执行结果重新选择

## Status

Accepted（已接受）

## Context

Tool 执行失败不一定意味着整个任务失败。

例如：

```text
SNMP Tool
   ↓
Connection Timeout
```

可能意味着：

```text
SNMP不可用
```

但任务：

```text
QUERY_DEVICE_STATUS
```

仍然可能通过：

```text
HTTP Tool
OPC UA Tool
Modbus Tool
```

完成。

Tool Registry 不应该自行判断：

> “SNMP失败，所以换HTTP。”

Pipeline 也不应该直接承担这种智能决策。

## Decision

执行失败后：

```text
Tool
 ↓
Execution Result
 ↓
Pipeline
 ↓
AgentContext
 ↓
LLM
```

LLM 根据新的执行上下文重新判断：

```text
继续当前方案

或者

选择其他Tool

或者

调整执行方式
```

Pipeline 负责执行，Registry 负责提供能力，LLM 负责决策。

## Consequences

形成：

```text
执行
 ↓
观察结果
 ↓
重新决策
 ↓
继续执行
```

的 Agent 闭环。

这为后续 Reflection（反思）机制提供基础。

---

# ADR-009：Tool Registry 不承担任务规划和业务结果判断

## Status

Accepted（已接受）

## Context

Tool Registry 很容易随着功能增加而逐渐承担：

```text
任务规划
Tool选择
业务判断
失败处理
重新规划
```

最终成为一个巨大的核心模块。

这与 Runtime 的整体架构原则不一致。

## Decision

严格限制 Tool Registry 的职责：

```text
Tool Registry

负责：
✓ Capability管理
✓ Tool管理
✓ Metadata管理
✓ 能力匹配
✓ Tool定位
✓ Tool注册
```

不负责：

```text
✗ Planner
✗ ExecutionPlan
✗ Pipeline
✗ LLM决策
✗ Reflection
✗ 业务结果分析
```

## Consequences

模块职责保持单一。

---

# 10. 最终架构决策总结

当前 Tool Registry 的核心架构：

```text
                         Action
                            ↓
                     Tool Registry
                            ↓
                   Capability Matching
                            ↓
                     Capability
                            ↓
                           LLM
                            ↓
                  Capability Selection
                            ↓
                  Capability's Tools
                            ↓
                           LLM
                            ↓
                      Tool Selection
                            ↓
                     Tool Registry
                            ↓
                       Tool Instance
                            ↓
                         Pipeline
                            ↓
                          Execute
                            ↓
                         Result
                            ↓
                      AgentContext
                            ↓
                           LLM
                            ↓
                  Continue / Re-select
```

最终确定的核心原则：

```text
1. Capability 是一级能力抽象
2. Tool 是 Capability 的具体实现
3. Capability 和 Tool 都拥有自己的 Metadata
4. 先选择 Capability，再选择 Tool
5. Registry 提供候选能力，LLM 做最终选择
6. LLM 只接收 Metadata，不接收 Java Tool 实例
7. Pipeline 负责 Tool 执行
8. Tool 失败后由 LLM 根据执行结果重新决策
9. V1 采用开发人员手工注册
10. 注册机制为未来自动发现和 MCP 保留扩展能力
11. Tool Registry 不负责 Planner、Pipeline 和业务判断
```

---

# 11. 当前阶段明确不解决的问题

以下问题暂时不进入 Tool Registry V1：

```text
MCP详细设计
自动发现机制
远程Tool
分布式Tool Registry
Tool版本管理
Tool计费
Tool成本调度
复杂权限中心
Tool市场
```

这些属于后续演进问题。

当前目标只有一个：

> **建立一个清晰、可扩展的 Agent 能力注册与发现机制。**
