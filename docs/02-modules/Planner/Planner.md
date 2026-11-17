# Planner（规划器）

> Module：Planner
>
> Version：1.1
>
> Status：Stable
>
> Depends：AgentContext
>
> Output：ExecutionPlan

---

# 一、模块定位（Module Position）

Planner 是 Agent Runtime 的规划模块。

它负责理解用户请求，并生成 Runtime 可以执行的 ExecutionPlan（执行计划）。

Planner 不参与任务执行，只负责规划。

在整个 Runtime 中，Planner 是连接用户请求与执行流程的桥梁。

---

# 二、为什么需要 Planner（Why）

如果没有 Planner，Runtime 收到用户请求后只能立即执行：

```
User Request → Runtime → LLM
```

Runtime 无法知道：

- 是否需要调用 Tool
- 是否需要查询 Memory
- 是否需要多个执行步骤
- 是否需要复杂任务编排

因此需要一个模块负责分析任务并制定执行计划。

Planner 的职责就是：

> 将用户请求转换为 Runtime 可以理解的执行计划。

---

# 三、模块职责（Responsibilities）

## 1. 分析用户目标（Goal Analysis）

理解用户真正想完成什么任务。

例如：

```
查询昨天 CPU 超过 80% 的服务器
↓
Goal：查询异常服务器
```

## 2. 制定执行计划（Planning）

根据目标生成 ExecutionPlan：

```
Goal → ExecutionPlan → PlanStep1 → PlanStep2 → PlanStep3
```

## 3. 返回 ExecutionPlan

Planner 的唯一输出是 ExecutionPlan，Runtime 后续所有执行均围绕它展开。

---

# 四、不负责什么（Non-Responsibilities）

Planner 不负责：

- Tool 调用
- LLM 调用
- Memory 操作
- Pipeline 调度
- 生命周期管理
- 网络通信
- 数据库存储
- Session 管理

Planner 只负责规划，不负责执行。

---

# 五、接口与输入输出（Interface / Input / Output）

Planner 接口（与代码一致，`planner/core/Planner.java`）：

```java
public interface Planner {
    ExecutionPlan generatePlan(Agent agent, AgentContext context);
    String getName();
}
```

输入（由 Runtime 提供）：

- `Agent agent`：Agent 静态定义（name / description / systemPrompt）
- `AgentContext context`：运行时上下文（userInput、conversationId、variables 等）

输出：

- `ExecutionPlan plan`

> 说明：V1 实现不接收独立的 Capability 清单参数；Planner 通过 AgentContext 获取所需信息。若后续需要"仅从已注册能力中选择 action"的约束，可在 Planner 注入 ToolRegistry 的能力清单（V1.1 可选增强）。

---

# 六、系统位置（Architecture Position）

Planner 位于 Pipeline 内部，作为 `PlannerNode` 参与节点模式执行：

```
User
↓
Runtime
↓
RuntimeLifecycle
↓
Pipeline
↓
PlannerNode（调用 Planner 生成 ExecutionPlan）
↓
ExecutorNode
```

Planner 负责规划，Pipeline 负责执行。

---

# 七、核心对象（Core Domain Objects）

## ExecutionPlan

ExecutionPlan 是 Runtime 的执行说明书，用于描述本次任务目标、执行步骤、当前执行状态、当前执行进度。ExecutionPlan 不负责真正执行。

## PlanStep

PlanStep 是 ExecutionPlan 中的最小执行单元。

V1 结构（与代码一致，`planner/model/PlanStep.java`）：

```
PlanStep
├── stepId          步骤唯一 ID（Trace、日志、事件使用）
├── name            步骤名称
├── description     详细任务描述（供 LLM 或人阅读）
├── action          能力标识（如 "QUERY_METRIC"），Pipeline 据此在 ToolRegistry 查找 Tool
├── inputMapping    数据契约（Map<参数名, RuntimeData JsonPath>）
├── outputKey       结果存储键（Tool 结果存入 RuntimeData 的键）
├── status          状态（PENDING / RUNNING / SUCCESS / FAILED / SKIPPED）
├── result          执行结果
└── errorMessage    失败时的错误信息
```

---

# 八、核心设计思想（Design Principles）

## Planner 负责 What

Planner 负责告诉 Runtime：需要完成什么任务。

```
分析昨天 CPU 异常服务器
```

Planner 不关心：使用哪个 Tool、使用哪个 LLM、如何执行。

## Runtime 负责 How

Runtime / Pipeline 根据 ExecutionPlan 决定谁执行、如何执行、执行顺序、异常处理。

Planner 与 Runtime 职责严格分离。

---

# 九、演进路线（Evolution）

## Version 1（已移除）

Rule Planner：使用固定规则生成 ExecutionPlan（原 `DefaultPlanner`，写死「查询→分析→报告」三步、零分支）。

已于 ADR-010 删除。原因：它作为兜底时会把「理解用户意图」静默降级成「永远走同一条流水线」，
对「你好」这类请求也去查指标，而调用方看到的是 `success=true` —— 假成功比明确失败更难排查。

## Version 2（当前）

LLM Planner（`LlmPlanner`，唯一实现）：由模型在一次调用里同时完成两件事 ——
判断本次是否需要工具，以及生成 0-8 步计划。

- 0 步表示「不需要工具」，由作答节点直接用模型知识回答（ADR-009）
- 工具能力对模型完全可见，包括基础版与全量版的差异（ADR-010）
- 契约不符 → 带错误反馈重试一次；仍失败或端点不可达 → 明确报错，不降级

## Version 3（未开始）

Hybrid Planner：根据任务类型自动选择 Rule / LLM Planner。
前提是 Rule Planner 真的具备判断能力 —— 否则它只是在制造假成功。
更现实的路径是先引入「观察-再规划」闭环（拿到工具结果后决定是否补步骤），
而不是复活一个固定编排。

最终返回统一 ExecutionPlan，Runtime 无需修改。

---

# 十、设计原则（Architecture Decisions）

本模块遵循以下平台原则：

- AP-009: Planner 负责规划，不负责执行
- AP-010: ExecutionPlan 是执行核心对象
- AP-021: Tool 调用必须经过管理层（Planner 不直接调 Tool）
- AP-027: Creator 与 Owner 分离（Planner 创建 ExecutionPlan，不拥有）
- AP-031: Planner 支持多种规划模式

---

# 十一、总结（Summary）

Planner 是 Agent Runtime 的规划中心：

```
用户请求 → 任务目标 → ExecutionPlan
```

Planner 不执行任何业务，始终遵循：

> Planner 负责 What（做什么），Runtime 负责 How（怎么做）。

未来无论采用规则规划、LLM 规划还是混合规划，都必须返回统一的 ExecutionPlan，从而保证 Runtime 保持稳定。
