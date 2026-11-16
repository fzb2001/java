# ADR-007：模型作答节点与跨轮事实携带

- 状态：已接受
- 日期：2026-11-12
- 相关：ADR-002（Pipeline 执行模型）、ADR-004（AgentContext 唯一通信通道）、ADR-005（工具选择）、ADR-006（计划契约）

## 背景

引入 LLM 之后，用户能正常「生成报告」，但一旦追问，行为就不对：

```
用户：检查 server-003 的内存情况并生成报告
系统：（报告）

用户：那怎么修复？
系统：（又一份 server-001 的完整报告）
```

两个彼此独立的原因：

1. **链路里没有作答环节。** `DefaultPipeline` 把最后一步的工具输出直接当成回答：
   `plan.setResult(runtimeData.get(lastStep.outputKey))` → `result.setData(plan.getResult())`。
   最后一个动作永远是 `GENERATE_REPORT`，所以回答永远是报告模板。模型只参与「规划」和「选工具」，
   执行完工具后没有第二次调用，它甚至不知道 CPU 是多少。

2. **RuntimeData 是执行级的，模型却当成会话级在用。** 追问时 Planner 写出
   `"serverId":"$.serverId"`（它以为上一轮的服务器还留在数据里），实际 `getByPath` 取到 null，
   `QueryMetricTool` 用默认值兜底，于是悄悄查了 server-001——HTTP 200、计划全绿，属于
   「能跑但结果错」。仅靠提示词纠正不可靠：本地 1.5B 模型在明确写了规则后依然照写 `$.serverId`。

## 决策

### 1. 新增作答节点 `ResponderNode`（@Order 3）

执行完计划后、落库前，用一次 LLM 调用把「用户问题 + 历史对话 + 各步工具结果」合成最终回答，
写入 `RuntimeResult.data`。

节点顺序改为：

```
MemoryLoad(0) → Planner(1) → Executor(2) → Responder(3) → MemoryPersist(4)
```

`MemoryPersistNode` 从 `@Order(3)` 顺延到 `@Order(4)`：它落库的 assistant 内容取自
`RuntimeResult.data`，必须先作答，历史里才是「回答」而不是原始工具输出。

### 2. 报告是否透传，交给模型判断

prompt 里写明：用户要「报告 / 巡检 / 体检」时从分隔线开始原样输出；提问或追问时直接回答。
不加「按关键词硬切」的规则开关——同一套链路既能出报告也能答问题，是这次改动的目的。

小模型常违规，因此在节点内做两处**展示层规范化**（只影响显示，不改语义）：

- `stripPreamble`：报告前若有 ≤20 字的短标签（如「生成报告：」），裁掉，
  否则前端认不出分隔线、报告会退化成普通文本；
- `normalize`：去掉 ``` 围栏、`**加粗**`、行内 `code` 的反引号——前端是纯文本渲染。

### 3. 会话事实携带：`MemoryLoadNode` 把 serverId 放进 RuntimeData

从「本轮用户输入」优先、其次「历史里最近一条用户消息」中提取 `server-\w+`，
写入 `RuntimeData.serverId`（已存在时不覆盖）。

这样 `$.serverId` 能真正解析到目标机器，不再静默回退默认值；模型写字面量也照样正确，
两种写法都能对上。

## 被否方案

| 方案 | 否掉的原因 |
|---|---|
| 在 `PlanResponseParser` 校验 `$` 引用必须指向本计划内的 outputKey | 校验通过不了会回退 `DefaultPlanner`，而规则 Planner 同样写 `$.serverId`，结果依旧是 server-001；只能留日志，治标不治本 |
| 让 `QueryMetricTool` 在 serverId 为 null 时抛错 | 用户本来就可以不指定服务器（用默认值），会把正常场景也误伤 |
| 把作答做成 `ANSWER` 工具由 Planner 规划 | Tool 只拿得到 `inputMapping` 的数据，拿不到会话历史；要么破 ADR-004 的边界，要么把历史塞进 RuntimeData 污染数据层 |
| 只改提示词，要求模型写死字面量 | 实测 1.5B 模型不遵守；换更大模型也只是概率提升，不能作为正确性保证 |

## 代价与限制

1. **每轮多一次模型调用**：本地 1.5B 约 +3~7s；`app.llm.answer-enabled=false` 可关闭，
   关闭后行为与改造前完全一致（`data` = 最后一步工具输出）。
2. **作答失败降级为工具原文**：超时、异常、空输出都保留原始工具结果，保证演示永远有结果。
3. ~~**`tokenUsage` / `modelName` 仍未写入 `RuntimeResult`**~~：已在 ADR-008 解决。
   一次执行有规划、选工具、作答多次调用，最终由 `LlmCallStats` 累加后由 `DefaultAgentRuntime` 统一回填，
   端点不返回 usage 时保持 `null`（Ollama 兼容端点即如此），不伪造 0。
4. **`serverId` 是启发式提取**：只认 `server-xxx` 形式。以后做结构化会话状态（槽位/实体）时替换掉。
5. **追问仍会完整跑一遍工具**（查询→分析→报告）：多花 1~2 秒，换来数据是当下的；
   等 Reflection/Memory 更成熟后，可以让规划器在「纯追问」时只跑必要步骤。

## 验证

| 场景 | 结果 |
|---|---|
| 「检查 server-003 的内存情况并生成报告」 | 计划 `QUERY→ANALYZE→REPORT`，返回报告，前端识别为结构化卡片 |
| 同一会话「那怎么修复？」 | 查询仍为 server-003，回答引用「内存 88%」并给内存相关建议，不再是报告 |
| 同一会话「给我一份 server-002 的完整报告」 | 返回 server-002 的报告，`serverId` 字面量覆盖了会话事实 |
| 单测 | 122 个全绿（新增作答节点 14 个、会话事实 4 个） |
