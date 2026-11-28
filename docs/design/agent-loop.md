# Agent Loop（工具循环）设计

> 最后校对：2026-11-28 · 与代码冲突时以代码为准

## 1. 一句话

把「先让模型排好整条计划，再按计划执行」换成「每轮把上一步结果交给模型，由它决定下一步，直到它不再请求工具」。

实现：`loop.AgentLoopExecutor`，由 `DefaultPipeline.execute()` 分流进入。

## 2. 与计划模式的差别

| 维度 | 计划模式（V1/V2） | 循环模式（V3，当前默认） |
|---|---|---|
| 决策时机 | 执行前一次决定全部步骤 | 每轮看到工具结果后再决定 |
| 工具协议 | 提示词 + JSON 计划 + 解析器校验 | 原生 `tools` schema + `tool_calls` |
| 参数来源 | 字面量或 `$.outputKey` 引用 | 模型直接给 JSON（可引用上游结果） |
| 工具失败 | 整条执行 Fail-Fast（可反思重试一次） | 转成 `ERROR:` 消息回灌，模型自行调整 |
| 收尾判据 | 计划执行完 | 模型本轮不再返回 `tool_calls` |
| 步数 | 预先可知，可展示 1/5 | 执行中产生，前端按「已发生步数」显示 |
| 上下文成本 | 一次规划 + 一次作答 | 每轮都重发全部消息与工具声明 |

计划模式没有删除：`app.loop.enabled=false` 即回退，用于对照「问题出在循环还是工具」。

## 3. 一次执行的消息序列

```
system : 循环工作方式 + Agent 职责
user   : 历史对话（截断）+ 本次请求
        ↓
[turn 1] assistant(tool_calls=[TRACE_REQUEST(service=order-service)])
         tool(tool_call_id=call_1, "{"service":"order-service","spanBreakdown":{...}}")
        ↓
[turn 2] assistant(tool_calls=[QUERY_LOGS, QUERY_METRIC_TREND])   ← 一轮多个调用
         tool(...)  tool(...)                                     ← 串行执行，各自回灌
        ↓
[turn 3] assistant(content="根因是 …")                             ← 没有 tool_calls = 收尾
```

要点：

- `assistant.tool_calls` 必须原样回放，否则下一轮模型看不到自己调过什么
- 工具结果必须按 `tool_call_id` 配对，不能拼进 user 文本
- 模型可以一轮发多个调用，本实现**串行执行**（工具都是本地只读，串行的复杂度收益比更高）

## 4. 预算与终止

| 预算 | 默认值 | 配置 | 超限行为 |
|---|---|---|---|
| 轮次 | 8 | `app.loop.max-turns` | 抛 `LlmException`，任务失败并落轨迹 |
| 工具调用数 | 20（跨轮累计） | `app.loop.max-tool-calls` | 同上 |
| 单次结果长度 | 4000 字符 | `app.loop.max-tool-result-chars` | 截断并标注「工具输出已截断」 |

轮次与调用次数分开限制：一轮里模型可能并行发多个调用，只限轮次挡不住单轮刷十个工具。

预算超限是**失败**，不是「尽力而为的成功」——回答里没有结论却标 success，前端无法区分「查完了」和「卡住了」。

## 5. 失败语义

| 情况 | 处理 | 任务结果 |
|---|---|---|
| 工具抛异常 | 转 `ERROR: <消息>` 回灌，轨迹记 `success=false` | 继续，可能成功 |
| 工具不存在 | 转 `ERROR: 没有匹配的工具` 回灌 | 继续 |
| 参数不是合法 JSON | 转 `ERROR: 参数不是合法 JSON` 回灌 | 继续 |
| 工具结果超长 | 截断后再回灌 | 继续 |
| LLM 调用失败 / 超预算 / 无回答 | 抛出 | 失败 |

工具失败不回滚是刻意的：循环的价值就在「错了能看到、能改」。把工具异常当任务失败，等于把模型的自愈能力关掉。

## 6. 与现有模块的关系

| 模块 | 变化 |
|---|---|
| `ToolRegistry` / `ToolSelector` | 复用。`action → 候选能力 → 候选工具` 的解析与计划模式完全一致 |
| `ToolActionCatalog` | 复用，循环把 `ActionDescriptor` 再翻译成 OpenAI `tools` schema（`LoopToolSchemas`） |
| `ExecutionHistory` / `ExecutionPlan` | 复用。每轮工具调用合成一个 `PlanStep` 并写历史，Trace 与前端时间线零改动 |
| 记忆 | 循环执行器自己读写（等价于 MemoryLoadNode + MemoryPersistNode），失败只告警 |
| `PlannerNode` / `ExecutorNode` / `ResponderNode` / `Reflection` | 循环模式下不参与。反思被「看到错误再决定」取代，不再需要单独判定 |
| SSE | 复用 sink：每步推 `step` 事件，收尾时整段推一次 `answer` |

## 7. 已知限制

- **回答不再逐 token 流式**：循环里的模型调用是非流式的（流式下解析 `tool_calls` 增量是另一套复杂度），
  收尾时整段推送一次。前端靠 `done` 事件兜底，不会缺字，但没有打字机效果。
- **模型会自行重组参数**：原生工具调用下参数由模型自由生成，它可能把多个工具输出合并成一个对象。
  `CORRELATE_EVIDENCE` 的证据类型校验会拒收（`ignoredInputs`），提示词也要求「原样传入」，
  但这仍是循环模式的主要失真来源，比计划模式的 `$.outputKey` 弱。
- **成本随轮次增长**：每轮重发全部消息与 13 个工具声明，实测一次 8 步排查 prompt 侧约 2.2 万 token。
- **没有并行工具执行**：模型一轮发多个调用时仍是串行。
- **没有子 Agent 与任务分解**：循环只解决「一个人边查边想」，不解决「分工协作」。

## 8. 观测

日志关键字：

```
Pipeline 进入工具循环模式
模型在第 N 轮判断任务已完成，进入作答
工具执行失败（已回灌给模型）: action=..., error=...
工具循环结束: traceId=..., 轮次=..., 工具步骤=..., 耗时=...
```

轨迹（`execution_trace` / `execution_step`）：

- `plan_id` 形如 `loop-<uuid>`，`goal` 为原始请求
- 每次工具调用一行，`selection_reason` / `selection_source` 仍是解析器的结论
- `prompt_tokens` 是**累计值**（多轮之和），不是单次调用
