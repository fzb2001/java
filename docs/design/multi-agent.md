# Multi-Agent（串行协作）设计

> 最后校对：2026-11-26 · 与代码冲突时以代码为准

## 1. 目标与边界

PRD M4 的最小闭环：**两个职责不同的 Agent 依次执行，前者的输出成为后者的输入，各自持有独立 Context，协作过程可在 Trace 中查回。**

明确不做：DAG 编排、并行调度、Agent 之间协商或投票、共享长期记忆。

## 2. 为什么单独一层，而不是塞进 Pipeline

`Pipeline` 的语义是「一个 Agent 执行一份计划」。若让某个 Node 去调用另一个 Agent：

- 两个 Agent 会共用同一个 `AgentContext`，**隔离性直接失效**，后续也无法解释"这条历史是谁写的"
- Pipeline 的失败语义是"一步失败即终止计划"，而编排层的语义是"一个阶段失败则整条链中止"，
  两者混在一起会出现"计划成功但链失败"的模糊状态
- Trace 会把两个 Agent 的步骤混进同一条记录，`step_index` 失去意义

所以编排层是**独立模块** `orchestration`：它只做调度，每次调度都调用同一个
`AgentRuntime.execute(agent, context)`，与单 Agent 执行走完全相同的链路（Memory / Trace / Reflection 全部生效）。

## 3. 执行模型

```
用户请求
   │
   ├─ 阶段 1：Agent A（新建 Context A）→ 输出文本 A_out
   │
   └─ 阶段 2：Agent B（新建 Context B，输入 = 模板 + A_out）→ 输出 B_out
```

阶段输入模板（`buildStageInput`）：

```
[用户原始请求] ...
[上游 Agent「A」的输出] ...
[你的任务] 基于以上结果完成你的职责。上游已经查过的数据不要重复查询。
```

三块缺一不可：原始请求保证下游知道**最终要什么**；上游输出是**数据来源**；
任务声明用来抑制"再查一遍"的冲动。

## 4. Context 隔离怎么保证

不是靠约定，而是结构上做不到共享：

- 每个阶段 `new AgentContext()`，`agentId` / `traceId` 各自独立
- 阶段之间只传递**一个字符串**（上游输出），不传 Context、不传 RuntimeData
- 共享的只有 `chainId`（用于串联 Trace）和 `conversationId`

单测直接断言 `assertNotSame(contextA, contextB)` 与 traceId 不等。

## 5. Trace 如何串联

每个阶段各自落一条 `execution_trace`，`chain_id` 相同；单 Agent 执行的 `chain_id` 为 null。

| 查询 | 行为 |
|---|---|
| `GET /api/traces?chainId=xxx` | 按执行顺序（时间正序）返回链上所有 trace |
| `GET /api/traces?conversationId=xxx` | 单 Agent 场景，时间倒序 |

前端协作模式不传 `conversationId`，由后端用 `chainId` 兜底：中间输出是被注入的合成提示词，
写进用户会话会污染历史记录。代价是协作结果刷新后不会出现在会话列表里——它是"一次编排"，
不是"一轮对话"。

## 6. 失败语义

任一阶段失败 → 整条链中止，`ChainResult.success=false`，**已执行阶段照常回传**。
HTTP 仍是 200，业务码 `-1`，`data` 里带已完成的阶段——否则前端只知道失败，看不到失败在第几步。

## 7. 验收记录（2026-11-26）

两个真实 Agent（指标查询 / 报告生成），请求「查一下 server-003 的内存和磁盘，然后给我一份报告」：

```
阶段 1  指标查询Agent    3 步（QUERY → ANALYZE → GENERATE_REPORT）  5.9s
阶段 2  报告生成Agent    0 步（直接作答，未重复查库）                5.0s
chainId e724644d-…      两条 trace 共享该值，按链查询顺序正确
```

阶段 2 的输入中确实包含阶段 1 的输出与原始请求，Context 为两个不同对象。

## 8. 已知限制

- **职责区分只靠提示词**，没有 action 级权限：上面验证里"指标查询 Agent"仍然调用了
  `GENERATE_REPORT`，因为 Planner 看到的 action 目录是全局的。要做硬隔离需要给 Agent
  增加 `allowedActions` 并过滤目录，属于 M4 之外的范围
- 只支持串行，阶段数上限 5
- 阶段间只传文本：结构化数据（Map）被序列化成 JSON 字符串，下游无法按字段引用 `$.xxx`
- 没有阶段级重试：某阶段内部仍有 Reflection，但整条链不重跑
