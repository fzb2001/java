# Memory ADR（Architecture Decision Record）

> Module: Conversation Memory
>
> Version: 1.0
>
> Status: Accepted

---

# ADR-001：历史存"事实表"，不建"记忆表"

## Status

Accepted

## Context

设计记忆时最直觉的做法是建一张 `memory` 表，把"Agent 记住的东西"存进去。
但"记住什么"是随策略变化的：今天是最近 N 条，明天是摘要，后天是向量召回。

如果按策略建表，策略一变就要迁数据。

## Decision

只存两类**事实**：

* `conversation`：会话容器
* `chat_message`：一条条消息，只追加、不修改

"记忆"是事实之上的**读取视图**：窗口、摘要、检索都是查询方式，不是存储实体。

## Consequence

* 换窗口策略只改查询，不动数据
* 摘要、向量检索都可以作为派生表独立演进（只加表，不改表）
* 代价：每次都要从原始消息计算视图，长会话需要索引与预算控制

## Related Principles

* AP-006: Conversation Context 与 Runtime Context 分离

---

# ADR-002：会话由前端 UUID 标识，首条消息时懒创建

## Status

Accepted

## Context

两种常见做法：

1. 后端自增主键，前端先请求"创建会话"再发消息
2. 前端生成 UUID，随首条消息一起提交

方案 1 的问题是：用户点开面板但没发消息，就会留下空会话；而且首条消息要等两次往返。

## Decision

* `conversation.id` 为 `VARCHAR(64)`，由前端生成 UUID
* 后端在**首条消息落库时** `selectById` → 不存在则 insert，存在则只刷新 `update_time`
* 并发插入撞主键时捕获 `DuplicateKeyException`，视为已存在

## Consequence

* 无空会话；一次请求完成"创建 + 落消息"
* 幂等：同一 `conversationId` 重复提交不会产生多条会话
* 代价：首轮执行失败（未走到 Persist）时不会创建会话——与"发起成功才实例化"语义一致

---

# ADR-003：记忆通过 Pipeline 节点接入，而不是 Controller

## Status

Accepted

## Context

最省事的做法是在 `RuntimeController` 里：执行前查历史、执行后落库。
但这会带来三个问题：

* 记忆逻辑散落在入口类，新增入口（定时任务、内部调用）要重复写
* 落库需要执行结果（`RuntimeResult`），Controller 拿到的是节点链产物，位置尴尬
* 违反"Pipeline 是唯一执行入口"

## Decision

拆成两个节点：

| 节点 | 顺序 | 职责 |
|---|---|---|
| `MemoryLoadNode` | `@Order(0)` | 读：加载最近 N 条到 `AgentContext` |
| `MemoryPersistNode` | `@Order(3)` | 写：落 user 消息与 assistant 结论 |

两个节点各自单一职责，只通过 `AgentContext` 交换数据（AP-008）。

## Consequence

* 任何执行入口都自动获得记忆能力
* 记忆失败只记 warn，不影响主流程——记忆是旁路
* 代价：节点顺序成为隐式契约（加载必须在 Planner 前，落库必须在 Executor 后）

---

# ADR-004：历史放 AgentContext，Planner 只读 Context

## Status

Accepted

## Context

Planner 需要历史，历史存在 Memory 模块。若让 Planner 直接调 `MemoryService`：

```text
planner → memory    ← 反向依赖，且 Planner 变成有状态
```

## Decision

`MemoryLoadNode` 把历史转成 `List<ConversationTurn>` 写入 `AgentContext.conversationHistory`，
Planner 只从 Context 读取。

`ConversationTurn` 放在 `agent.domain` 而不是 `memory` 模块，保证 Planner 不依赖 Memory。

## Consequence

* 依赖方向保持单向：`memory → agent.domain`，Planner 不认识 Memory
* 一次执行内的历史是**快照**：执行期间不会变，便于复现
* 换成摘要/检索时，只换 Load 节点的填充逻辑，Planner 不改

## Related Principles

* AP-007: 一个 Node 只负责一种能力
* AP-008: Node 之间禁止直接调用，只通过 AgentContext 共享

---

# ADR-005：窗口只截断，不做摘要

## Status

Accepted

## Context

长会话必然超出上下文预算，两条路：

1. **截断**：取最近 N 条，旧的直接丢
2. **摘要**：调用模型把旧对话压成一段话

摘要更"聪明"，但需要额外一次 LLM 调用（成本 + 延迟 + 失败路径），
而且摘要自身的质量难以验证——一旦摘错，后续所有轮次都被污染。

## Decision

M1 只做截断，两道闸门：

* 条数：`app.memory.window-size`（默认 10）
* 字符：`app.llm.history-max-chars`（默认 1200），超出丢弃最旧

## Consequence

* 零额外成本、零额外失败路径，行为可预测
* 长会话早期信息会丢——这是明确的已知限制，不是 bug
* 未来加摘要时，用独立表 `conversation_summary(covered_until_message_id, model, ...)` 承载，
  不塞进 `conversation` 列（一段文本无法表达"覆盖到哪条"）

---

# ADR-006：历史以文本段落注入 user prompt，不伪装成 assistant 消息

## Status

Accepted

## Context

OpenAI 兼容协议下，注入历史有两种写法：

1. 历史作为若干 `user` / `assistant` 消息，排在当前 `user` 消息之前
2. 历史作为**当前 user 消息里的一段文本**

方案 1 更符合 chat 语义，但本系统的 assistant 历史是**几百字的散文式报告**。
把它放进消息列表，小模型（1.5B）会倾向模仿这种风格，从而破坏 system prompt 里
"只输出 JSON"的约定。

## Decision

采用方案 2：在 user prompt 内渲染为一段带标记的文本，并明确声明"不要直接回复这些内容"。

同时做三件事控制体积：

* 单条消息压成一行并截断 200 字
* 总预算 `history-max-chars`，超出丢弃最旧
* 无历史时不渲染该段落（提示词与改造前完全一致）

## Consequence

* 输出格式稳定性优先于协议"正统性"
* 代价：不符合多轮 chat 的常规写法，模型对角色边界理解略弱
* 若将来换成更大模型或固定 JSON mode，可重新评估方案 1

## Verification

真实模型（`qwen2.5-coder:1.5b`）两轮对照：

| 请求 | 历史 | 结果 |
|---|---|---|
| 检查 server-003 的内存 | — | `serverId=server-003` |
| 那它的磁盘呢 | 同会话 | `serverId=server-003` ✅ |
| 那它的磁盘呢 | 新会话 | `serverId=server-001`（默认值） |

---

# ADR-007：消息查询与窗口加载是两个方法

## Status

Accepted

## Context

两者都读 `chat_message`，看似可以合并成一个"查消息"方法。但用途不同：

| 用途 | 需要的字段 | 条数来源 |
|---|---|---|
| 喂给 Planner | `role` + `content` | `window-size`（配置） |
| 给前端展示 | `id` + `role` + `content` + `traceId` + 时间 | 请求参数 `limit` |

合并会导致：要么给模型塞了用不到的字段，要么前端拿不到 `traceId` 无法反查轨迹。

## Decision

* `loadWindow(conversationId)` → `List<ConversationTurn>`（只给模型）
* `listMessages(conversationId, limit)` → `List<ChatMessage>`（给前端）

HTTP 层只暴露后者，`content` **完整返回不截断**：它本身就是结论，截断后不可用，
控制体量靠 `limit`（默认 50、上限 200）。

## Consequence

* 两个调用点的契约各自清晰，互不影响
* 代价：两个方法都查同一张表，实现上有少量重复（查询逻辑复用仓储）

---

# ADR-008：会话不存在时，消息接口返回空数组而不是 404

## Status

Accepted

## Context

`GET /api/conversations/{id}/messages` 对不存在的会话，可以返回 404，也可以返回 `[]`。

## Decision

返回 `200 + data: []`。

理由：这是一个**集合资源**。前端打开会话时希望拿到"这个会话的消息列表"，
空列表是合法答案；404 会把"会话还没有消息"和"会话 ID 错了"混在一起，
反而要求前端做无意义的错误分支。

## Consequence

* 前端只需处理一种成功形态
* 代价：真正的错误 ID 不会报错，排查时靠日志
* 若将来需要区分，可加 `GET /api/conversations/{id}` 单独判断会话是否存在
