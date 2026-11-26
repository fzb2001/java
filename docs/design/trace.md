# Trace 模块设计

> 最后校对：2026-11-18 · 与代码冲突时以代码为准

## 1. 解决什么问题

`ExecutionHistory` 只在内存里，请求结束即销毁；SSE 的 `done` 事件虽然返回 `traceId`，
但拿它去查不到任何东西——它只是日志关联符。

Trace 把「这一次到底发生了什么」落成两张表，使失败后能回答：
第几步、用了哪个工具、为什么选它、耗时多少、入参出参是什么。

## 2. 数据模型

```
execution_trace   一次执行一行    trace_id(PK) / conversation_id / plan / status / 耗时 / token
execution_step    一个步骤一行    trace_id + step_index / action / tool / 选择理由 / 入参出参 / reflection
```

为什么不用「整条轨迹一个 JSON 列」：查询要按步骤排序、按成功与否过滤，Reflection 要按步骤
回写结论；JSON 会让这些操作退化成应用层解析。

`input_json` / `output_json` 存序列化后的工具入参出参，**超过 8KB 截断**并追加 `(truncated)`：
一条报告可能上万字，完整存进去会让单行膨胀到 MB 级，排查时也用不到全文。

## 3. 写入时机

只有一个写入点：`DefaultAgentRuntime#execute` 的收口，在 `backfillLlmStats` 之后。

```
lifecycle.start → execute → finish/failed
                                   ↓
                          backfillLlmStats   ← token / modelName / toolCalls
                                   ↓
                          traceService.persist
```

不用 `@Order(5)` 的 Pipeline 节点的原因：`modelName` / `tokenUsage` 是在 Pipeline 跑完之后
才由 Runtime 回填的，节点落库会永远写入 null 统计。

这样还有一个副作用收益：**规划阶段就抛异常**的请求也走同一个收口，会写一条
`step_count = 0` 的轨迹——而那恰好是最需要排查的一类失败。

`TraceService.persist` 以 traceId 幂等（先 `exists`），因此重复调用只会写一次。
落库失败只记 warn，不影响已经成功的请求。

## 4. 查询接口

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/traces/{traceId}` | 汇总行 + 全部步骤（按 step_index 升序）；不存在返回 404 |
| GET | `/api/traces?conversationId=&limit=` | 会话内最近若干条摘要（不含步骤）；limit 默认 20、上限 200 |

与 `/api/conversations/{id}/messages` 的分工：消息接口返回「结论」，本接口返回「过程」。

## 5. 为 Reflection 预留

`execution_step` 已有 `reflection` 与 `retry_count` 两列，M3 接入时不需要改表：
失败步骤的反思结论（RETRY / SWITCH_TOOL / ABORT + 理由）与重试次数直接写回该行，
反思读取上一次失败时也只需要 `traceId + step_index` 定位。

## 6. 前端展示

聊天页每条助手消息的脚注有 `trace xxxxxxxx` 芯片，点击打开右侧抽屉：

- 汇总：状态、耗时、模型、token（prompt / completion）
- 步骤时间线：序号、名称、action、工具、耗时、成功/失败、重试次数
- 展开项：工具入参 / 出参 JSON（前端做一次美化，失败则原样展示）
- 有反思结论的步骤单独一行显示（如 `RETRY: 网络读取超时属瞬时错误，可重试`）

按需加载：点击时才请求 `/api/traces/{traceId}`，不随消息列表预取。

## 7. 已知限制

- 步骤与工具是 1:1，同一工具多次重试会产生多行（靠 `retry_count` 区分）
- 轨迹只追加不清理，暂无归档策略
- 抽屉只读，不支持按步骤筛选或对比两次执行
