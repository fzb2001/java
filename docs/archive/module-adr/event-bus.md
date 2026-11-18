# EventBus（事件总线）

> Module: Agent Runtime Core
>
> Version: 1.0
>
> Status: Design Stable
>
> Role: Event Communication（事件通信）

---

# 一、模块定位（Position）

EventBus 负责模块之间的事件通信：发布事件、订阅事件、解耦模块。

它只负责通知，不负责业务处理。

状态变化必须可观察（AP-028）：重要状态变化（步骤开始、步骤完成、计划完成）通过 EventBus 发布事件，供 Monitoring、Debug、Reflection 使用。

---

# 二、为什么需要 EventBus（Why）

没有 EventBus 时，模块间状态通知需要直接调用：

```
Pipeline → 直接调用 Monitoring 模块
Pipeline → 直接调用 Logging 模块
```

导致：模块耦合、新增观察者需要修改发布方。

引入 EventBus 后：

```
Pipeline → EventBus.publish(事件) → 订阅者（任意数量）
```

发布方与订阅方完全解耦，新增订阅者无需修改发布方。

---

# 三、接口（Interface）

接口定义（与代码一致，`event/EventBus.java`）：

```java
public interface EventBus {

    // 发布事件
    void publish(Event event);

    // 订阅指定类型的事件
    <T extends Event> void subscribe(Class<T> eventType, Consumer<T> handler);

    // 取消订阅
    <T extends Event> void unsubscribe(Class<T> eventType, Consumer<T> handler);
}
```

---

# 四、事件基类（Event）

所有事件继承 `event/Event.java`：

| 字段 | 说明 |
|-|-|
| eventId | 事件唯一 ID（UUID） |
| eventType | 事件类型（字符串，如 "PLAN_STEP_STARTED"） |
| traceId | 全链路追踪 ID |
| timestamp | 事件发生时间 |

---

# 五、V1 事件目录（Event Catalog）

与代码实现一致，V1 定义三个事件：

## 1. PlanStepStartedEvent（PLAN_STEP_STARTED）

PlanStep 开始执行时发布。

字段：planId、stepId、stepName、action、planStep、traceId

## 2. PlanStepCompletedEvent（PLAN_STEP_COMPLETED）

PlanStep 执行完成（成功或失败）时发布。

字段：planId、stepId、stepName、action、success、result、errorMessage、duration（耗时 ms）、planStep、traceId

## 3. ExecutionPlanCompletedEvent（EXECUTION_PLAN_COMPLETED）

ExecutionPlan 整体完成（成功或失败）时发布。

字段：planId、planName、goal、success、result、errorMessage、totalSteps、completedSteps、duration、executionPlan、traceId

> 注：早期文档中的 `PlanStartedEvent` / `StepStartedEvent` / `StepCompletedEvent` / `ToolExecutedEvent` / `PlanCompletedEvent` 均已废弃，统一为以上三个事件。

---

# 六、默认实现（DefaultEventBus）

实现要点（`event/DefaultEventBus.java`）：

- 使用 `ConcurrentHashMap<Class<? extends Event>, CopyOnWriteArrayList<Consumer<? extends Event>>>` 存储订阅者，保证线程安全。
- `publish` 按事件的实际 Class 精确匹配订阅者；单个订阅者处理异常不影响其他订阅者。
- `subscribe` / `unsubscribe` 按事件类型注册 / 移除处理器。

---

# 七、与各模块的关系

| 模块 | 关系 |
|-|-|
| Pipeline | 发布 PlanStepStarted / PlanStepCompleted / ExecutionPlanCompleted |
| Monitoring / Debug / Reflection | 订阅事件（V1 预留，未实现具体订阅者） |
| EventBus | 只负责事件传播，不负责业务处理 |

---

# 八、未来演进

## Version 1

- 同步进程内事件总线
- 精确类型匹配

## Version 2

- 异步事件（线程池）
- 通配 / 父类匹配订阅
- 事件持久化、重放
- 跨进程事件（MQ / Kafka）

---

# 九、总结

EventBus 核心原则：

1. EventBus 负责通知，不负责业务。
2. 状态变化必须可观察（AP-028）。
3. 发布方与订阅方解耦。

一句话：

> EventBus 是模块之间的"广播站"：发布者只管喊话，谁听、听了做什么，EventBus 一概不管。

---

# 相关架构原则

- AP-004: EventBus 负责事件传播
- AP-028: 状态变化必须可观察
- AP-012: Context 负责数据共享，Event 负责状态通知
