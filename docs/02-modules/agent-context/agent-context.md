# AgentContext（Agent 运行上下文）

> Module: Agent Runtime Core
>
> Version: 1.1
>
> Status: Design Stable
>
> Role: Runtime Execution Context（运行执行上下文）

---

# 一、模块定位（Position）

AgentContext 是 Agent Runtime 在一次任务执行期间维护的核心上下文。

它负责保存：

- 当前任务执行状态（state）
- ExecutionPlan
- RuntimeData（业务数据）
- ExecutionHistory（执行轨迹）
- 系统元数据（agentId / userId / traceId / source）

它是 Runtime 各模块之间共享的信息载体。

整体关系：

```
Conversation
   |
   |
Runtime Request
   |
   |
AgentContext
   |
   |
Planner / Pipeline / Tool / Reflection
```

---

# 二、为什么需要 AgentContext

在简单 LLM 应用中：

```
User Message → Prompt → LLM
```

上下文通常只是历史消息。

但是 Agent 系统中：

```
User → Planner → ExecutionPlan → Pipeline → Tool → Reflection
```

过程中产生大量状态：

- 当前执行到哪里
- 哪些步骤完成
- Tool 返回什么
- 中间分析结果
- 下一步需要什么数据

这些信息不能只依靠 Conversation 保存，因此需要独立 Runtime Context。

---

# 三、核心设计原则

## 1. AgentContext 属于一次执行

生命周期：`Create → Execute → Complete → Persist / Destroy`，不代表长期会话。

## 2. ConversationContext 与 AgentContext 分离

Conversation 负责用户与 Agent 交流历史，AgentContext 负责一次任务执行过程。

---

# 四、整体结构（V1）

与代码实现一致（`agent/domain/AgentContext.java`）：

```
AgentContext
├── conversationId        会话 ID（关联 Conversation Layer，用于拉取历史消息）
├── userInput             用户输入内容
├── variables             会话动态变量（Map<String, Object>）
├── state                 执行状态（State 枚举）
├── executionPlan         执行计划（Planner 生成）
├── runtimeData           运行数据（PlanStep 间数据传递）
├── executionHistory      执行历史（Reflection / Debug / Monitoring / Trace）
├── agentId               Agent ID
├── userId                用户 ID（权限校验、个性化）
├── traceId               全链路追踪 ID
└── source                调用来源（"WEB" / "API" / "CRON"）
```

> 说明：V1 不再使用 `ExecutionContext` / `Metadata` 包装类，`executionPlan`、`runtimeData`、`executionHistory` 以及元数据字段直接挂在 AgentContext 上，减少对象层级。

---

# 五、state（执行状态）

记录 Agent 当前执行状态，取值来自 `common.enums.State`：

```
CREATED → RUNNING → FINISHED / FAILED
```

由 RuntimeLifecycle 负责更新（start 置 RUNNING，finish 置 FINISHED，failed 置 FAILED）。

---

# 六、executionPlan（执行计划）

描述任务如何执行。由 Planner 生成，由 Pipeline 执行。

```
分析服务器异常
Step1: 获取指标
Step2: 分析原因
Step3: 生成报告
```

---

# 七、RuntimeData（运行数据）

负责 PlanStep 之间的数据传递。

注意：

RuntimeData 保存的是执行数据，不是执行记录。

例如：

```
Step1 输出 serverMetric = {cpu:95}
→ 存入 RuntimeData
Step2 读取 serverMetric
```

数据模型 V1：

```java
Map<String, Object>
// {
//   "serverMetric": { "cpu": 95 }
// }
```

支持 `getByPath(jsonPath)` 按 JsonPath 取值（如 `$.serverMetric`）。

未来升级：DataObject + Schema + Validation（AP-038）。

---

# 八、ExecutionHistory（执行历史）

负责记录 Agent 执行轨迹。

例如：

```
Step1 调用 SNMPTool 成功 耗时200ms
Step2 调用 LLM 成功
```

用于：Reflection、Debug、Monitoring、Trace。

注意：

ExecutionHistory 不是 RuntimeData。

- RuntimeData：业务数据（CPU=95%）
- ExecutionHistory：执行过程记录（调用SNMP、耗时200ms、成功）

---

# 九、元数据（Metadata 字段）

以下元数据字段由 Runtime 在创建 AgentContext 时注入，后续模块（特别是 Planner）可通过 `conversationId` 主动查询 Conversation Layer 的历史消息：

| 字段 | 说明 |
|-|-|
| agentId | Agent ID |
| conversationId | 关联的会话 ID |
| userId | 发起人 ID |
| traceId | 全链路日志追踪 |
| source | 调用来源（"WEB" / "API" / "CRON"） |

---

# 十、AgentContext 生命周期

创建：

```
User Request → Runtime → Create AgentContext
```

执行：

```
Planner → ExecutionPlan → Pipeline → Tool → Reflection
```

所有模块共享 Context。

结束：

```
Response → Persist → Complete
```

---

# 十一、AgentContext 与各模块关系

| 模块 | 关系 |
|-|-|
| Runtime / RuntimeLifecycle | 创建 AgentContext，管理生命周期，更新 state |
| Planner | 读取 context（UserInput / conversationId），生成 ExecutionPlan 并写入 |
| Pipeline | 读取 executionPlan / runtimeData，更新 runtimeData / executionHistory |
| Tool | 产生 RuntimeData，记录 ExecutionHistory |
| Reflection（V2） | 读取 ExecutionHistory 分析执行结果 |

---

# 十二、LLM Context 构建

LLM 不直接读取整个 AgentContext，Runtime 需要转换。

输入：Conversation + Memory + AgentContext

生成：LLM Context

例如：

```
历史:    昨天服务器异常
当前任务: 分析CPU问题
当前状态: Step2
数据:    CPU=95%
```

---

# 十三、未来演进

## Version 1

内存 Context：

```
Runtime → AgentContext
```

## Version 2

持久化 Context：

```
AgentContext → Redis → Database
```

支持任务恢复、长流程执行。

## Version 3

分布式 Context，支持 Multi-Agent、Long Running Task。

---

# 十四、总结

AgentContext 核心原则：

1. 保存一次任务执行状态。
2. 不保存长期对话。
3. Conversation 与 Runtime Context 分离。
4. RuntimeData 负责数据流转。
5. ExecutionHistory 负责执行记录。

一句话：

> AgentContext 是 Agent 运行期间的共享状态空间。

---

# 相关架构原则

- AP-007: AgentContext 是运行状态空间
- AP-008: 一个 AgentContext 对应一个 ExecutionPlan
- AP-012: Context 负责数据共享，Event 负责状态通知
- AP-017: RuntimeData 负责步骤间数据流转
- AP-018: RuntimeData 与 ExecutionHistory 分离
- AP-019: AgentContext 不是长期存储
- AP-034: Context 必须保持最小化
