# RuntimeLifecycle（运行时生命周期）

> Module: Agent Runtime Core
>
> Version: 1.0
>
> Status: Design Stable
>
> Role: Runtime Lifecycle Manager（运行时生命周期管理器）

---

# 一、模块定位（Position）

RuntimeLifecycle 负责管理 Agent 一次执行的完整生命周期。

它定义并驱动固定的执行流程：

```
start() → execute() → finish() / failed()
```

它是 Runtime 与 Pipeline 之间的协调层：Runtime 负责整体调度，Lifecycle 负责阶段转换与 Pipeline 调用。

---

# 二、为什么需要 RuntimeLifecycle（Why）

如果没有 Lifecycle，Runtime 需要直接处理：

- 执行前的初始化和准备
- Pipeline 的调用
- 执行后的清理收尾
- 异常处理

这会导致 Runtime 承担过多职责，难以扩展钩子（hooks）。

因此增加 Lifecycle：

```
Runtime          → 总调度，只负责 start / execute / finish / failed 的顺序
↓
RuntimeLifecycle → 阶段转换 + 钩子回调 + Pipeline 调用
↓
Pipeline         → 具体执行
```

---

# 三、接口（Interface）

接口定义（与代码一致，`runtime/core/lifecycle/RuntimeLifecycle.java`）：

```java
public interface RuntimeLifecycle {

    // 开始执行：Pipeline 执行前的初始化和准备
    RuntimeResult start(Agent agent, AgentContext context, RuntimeResult result);

    // 执行 Pipeline：调用具体业务逻辑
    RuntimeResult execute(Agent agent, AgentContext context, RuntimeResult result);

    // 完成执行：成功后的清理和收尾
    RuntimeResult finish(Agent agent, AgentContext context, RuntimeResult result);

    // 执行失败：异常处理
    RuntimeResult failed(Agent agent, AgentContext context, RuntimeResult result, Exception e);

    // 获取当前生命周期阶段
    LifecycleStage getCurrentStage();
}
```

---

# 四、生命周期阶段（LifecycleStage）

阶段枚举 `LifecycleStage`（与代码一致）：

| 枚举 | code | 说明 |
|-|-|-|
| INITIALIZED | initialized | 初始化完成（默认阶段） |
| STARTED | started | 已启动（start 后） |
| EXECUTING | executing | 执行中（execute 后） |
| FINISHED | finished | 已完成（finish 后） |
| FAILED | failed | 执行失败（failed 后） |
| CANCELLED | cancelled | 已取消（V2 预留，V1 不触发） |

阶段转换：

```
INITIALIZED → STARTED → EXECUTING → FINISHED
                          ↓
                         FAILED
```

---

# 五、与 Agent State 的关系

LifecycleStage（运行时阶段）与 AgentContext.state（Agent 执行状态，`State` 枚举）是两个不同维度：

| 维度 | 枚举 | 维护者 | 取值 |
|-|-|-|-|
| 运行时阶段 | LifecycleStage | RuntimeLifecycle | INITIALIZED / STARTED / EXECUTING / FINISHED / FAILED / CANCELLED |
| Agent 执行状态 | State | RuntimeLifecycle（写入 context） | CREATED / RUNNING / FINISHED / FAILED |

映射关系（DefaultRuntimeLifecycle 实现）：

| Lifecycle 方法 | LifecycleStage | context.state |
|-|-|-|
| start() | STARTED | RUNNING |
| execute() | EXECUTING | 不变 |
| finish() | FINISHED | FINISHED |
| failed() | FAILED | FAILED |

---

# 六、执行流程（Execution Flow）

`DefaultAgentRuntime.execute` 中的完整流程：

```
1. RuntimeResult result = new RuntimeResult()
2. result = lifecycle.start(agent, context, result)
3. result = lifecycle.execute(agent, context, result)
4. result = lifecycle.finish(agent, context, result)
   （任何一步抛异常 → lifecycle.failed(agent, context, result, e)）
5. 计算 duration，返回 result
```

---

# 七、与各模块的关系

| 模块 | 关系 |
|-|-|
| Runtime（DefaultAgentRuntime） | 调用 start → execute → finish / failed |
| Pipeline | execute() 阶段调用 pipeline.execute()（节点模式） |
| AgentContext | 更新 context.state（RUNNING / FINISHED / FAILED） |
| EventBus | 预留：阶段转换可发布事件（V1 未实现） |

---

# 八、未来演进

## Version 1

固定线性生命周期：

```
start → execute → finish / failed
```

## Version 2

- 阶段事件发布（LifecycleStarted / LifecycleCompleted 等）
- 钩子扩展点（before / after 回调）
- CANCELLED 状态真正生效（人机交互、异步审批）
- 失败重试接入

---

# 九、总结

RuntimeLifecycle 核心原则：

1. 生命周期由 Runtime 驱动，但阶段管理由 Lifecycle 负责。
2. LifecycleStage 与 State 是两个不同维度。
3. Pipeline 调用收敛在 execute() 阶段。
4. 异常统一由 failed() 处理。

一句话：

> RuntimeLifecycle 是 Agent 一次执行的"节拍器"，决定何时开始、何时执行、何时结束、失败如何处理。

---

# 相关架构原则

- AP-001: Runtime 是协调中心，而不是执行中心
- AP-005: Agent 生命周期与任务生命周期分离
- AP-011: Pipeline 负责执行编排
