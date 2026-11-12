# 07 - Memory（会话记忆）

> Mini Agent Runtime - Conversation Memory Design

---

# 1. 模块定位

Memory 是 Agent Runtime 的**会话记忆层**。

它不负责规划，也不负责执行，只做两件事：

* 执行前，把"这个会话说过什么"交给 Planner
* 执行后，把"这一轮说了什么"落成事实

核心目标：

> 让一次执行从"孤立的一问一答"变成"一段连续的对话"。

没有它，Agent 每次都是第一次见到用户：第二轮说"那它的磁盘呢"，模型不知道"它"指谁。

---

# 2. 职责边界

| 做什么 | 不做什么 |
|---|---|
| 存会话与消息（事实） | 存"记忆"（记忆是读取策略，不是实体） |
| 按条数 + 字符预算组装历史 | 摘要压缩（需要额外 LLM 调用，见 ADR-005） |
| 把历史放进 `AgentContext` | 让 Planner 直接依赖 Memory 模块 |
| 提供消息查询接口 | 用户体系 / 权限 / 多租户隔离 |

一句话：**Memory 只提供原料与读取窗口，怎么用是 Planner 和前端的事。**

---

# 3. 数据模型

```text
conversation (1) ──── (N) chat_message
```

| 表 | 定位 | 关键点 |
|---|---|---|
| `conversation` | 容器，有生命周期 | `id` 用前端 UUID，首条消息时懒创建 |
| `chat_message` | 原子事实，只追加 | 自增 `id` 作为排序依据，`trace_id` 关联本次执行 |

## 3.1 字段决策

**conversation**

| 字段 | 类型 | 理由 |
|---|---|---|
| `id` | `VARCHAR(64)` | 前端已生成 UUID，后端可直接幂等 upsert |
| `agent_id` | `BIGINT` | 会话归属哪个 Agent，`null` 时后续补齐 |
| `user_id` | `VARCHAR(64)` | 为多用户留位，当前不做隔离 |
| `title` | `VARCHAR(200)` | 取首条用户消息截断（30 字），摘要上线后再换 |
| `create_time` / `update_time` | `DATETIME` | 后者作最后活跃时间，会话列表排序用 |

**chat_message**

| 字段 | 类型 | 理由 |
|---|---|---|
| `id` | `BIGINT AUTO_INCREMENT` | 高频追加，有序且省空间 |
| `conversation_id` | `VARCHAR(64)` | 必填 |
| `role` | `VARCHAR(16)` | `user` / `assistant` / `system`，可读性优先，需要时在 Java 层枚举化 |
| `content` | `MEDIUMTEXT` | 报告可能超过 `TEXT` 的 64KB |
| `trace_id` | `VARCHAR(64)` | 把一条消息关联到一次执行，M2 Trace 的查询入口 |
| `create_time` | `DATETIME` | 展示用 |

## 3.2 索引与约束

```sql
KEY idx_conv_id (conversation_id, id)   -- 覆盖最高频的"取某会话最近 N 条"
KEY idx_trace (trace_id)                -- 从消息反查执行轨迹
```

* **按 `id` 排序而不是 `create_time`**：`DATETIME` 只精确到秒，同秒多条顺序不稳定
* **不建外键**：与现有 `agent` / `system_user` 风格一致，由应用层保证
* **不加唯一约束**：同一会话允许重复内容（用户可能重复提问）

---

# 4. 执行流程

Memory 通过两个 Pipeline 节点接入，而不是塞进 Controller（ADR-003）。

```text
RuntimeController
  └─ DefaultPipeline.executePlan
       ├─ MemoryLoadNode   @Order(0)   ← 读：最近 N 条 → conversationHistory
       │                                 并把会话事实 serverId 写入 RuntimeData
       ├─ PlannerNode      @Order(1)   ← Planner 组装提示词时读取历史
       ├─ ExecutorNode     @Order(2)   ← 执行计划
       ├─ ResponderNode    @Order(3)   ← 模型作答（ADR-007）
       └─ MemoryPersistNode @Order(4)  ← 写：落 user 消息 + assistant 结论
```

> 事实携带：`RuntimeData` 是执行级的，上一轮的结果不会自动带过来，而模型习惯写
> `"serverId":"$.serverId"`。`MemoryLoadNode` 会优先从本轮输入、其次从历史里提取
> `server-\w+` 放进 `RuntimeData.serverId`，避免追问时静默退回默认服务器（ADR-007）。

**为什么用节点而不是 Controller**

* Pipeline 是唯一执行入口，记忆属于执行链的一环，不该散落在入口类里
* 落库需要结果对象（`RuntimeResult`），只有节点链里才拿得到
* 两个节点各自单一职责：一个只读，一个只写

**降级约定**

| 情况 | 行为 |
|---|---|
| `conversationId` 为空 | 两个节点都直接跳过，行为与未接入记忆完全一致 |
| 落库抛异常 | 只记 warn，**不改变执行结果**（记忆是旁路，不是主流程） |
| 会话已存在 | 只刷新 `update_time`，不覆盖标题与归属 |

---

# 5. 窗口策略

## 5.1 两道闸门

| 闸门 | 配置 | 作用 |
|---|---|---|
| 条数 | `app.memory.window-size`（默认 10） | 控制"带几轮" |
| 字符 | `app.llm.history-max-chars`（默认 1200） | 控制"占多少 prompt" |

只按条数不够：一条报告就有 300+ 字，10 条足以把小模型的上下文挤满并拖慢推理。

## 5.2 历史如何进提示词

```text
历史对话（帮助理解指代与省略，不要直接回复这些内容）：
用户: 检查 server-003 的内存情况并生成报告
助手: ========== 服务器指标分析报告 ========== 服务器: server-003 …
用户请求: 那它的磁盘呢
```

三个取舍（详见 ADR-006）：

1. **作为文本段落，不伪装成 `assistant` 消息**：历史里是散文式报告，放进消息列表会让小模型模仿它，破坏"只输出 JSON"
2. **单条压成一行并截断 200 字**：换行与缩进对规划没有价值
3. **预算不够时丢弃最旧**，保留最近几轮

---

# 6. 对外接口

## 6.1 服务层

| 方法 | 用途 | 说明 |
|---|---|---|
| `loadWindow(id)` | 喂模型 | 只取 `role` + `content`，条数由 `window-size` 决定 |
| `appendUserMessage(...)` | 落库 | 首条消息触发会话懒创建并生成标题 |
| `appendAssistantMessage(...)` | 落库 | 会话不存在时也会创建，标题留空 |
| `listMessages(id, limit)` | 给前端 | 带 `id` / `traceId` / 时间，条数由调用方指定 |

**为什么读要分两个方法**：喂模型的窗口和给用户看的列表，字段、条数、顺序要求都不同；合成一个会让两边都别扭。

## 6.2 HTTP

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/conversations/{id}/messages?limit=50` | 时间正序；`limit` 默认 50、上限 200；会话不存在返回 `[]` |

`content` **完整返回不截断**：它本身就是结论，截断后不可用；控制响应体量靠 `limit`。

---

# 7. 已知限制

| 限制 | 影响 | 计划 |
|---|---|---|
| user 消息在执行结束后才落库 | 执行在 Persist 之前抛异常，这一轮用户消息会丢 | 可改为 Load 节点先落 user |
| 窗口只截断、不摘要 | 长会话早期信息会丢 | M2 之后加 `conversation_summary` 表 |
| 无分页游标 | 消息超过 200 条只能取最近 200 | 需要时加 `beforeId` |
| 无用户隔离 | `user_id` 只记录不校验 | 接入用户体系时补 |
| 标题靠截断 | 可读性一般 | 摘要上线后由模型生成 |

---

# 8. 演进路线

```text
M1（当前）  消息落库 + 窗口 + 历史注入 + 查询接口
  ↓
摘要        conversation_summary(covered_until_message_id, model, ...)  ← 只加表，不改现有表
  ↓
检索        message_embedding（向量召回），窗口 + 摘要 + 检索三者组合
  ↓
跨会话/跨用户记忆   需要显式的记忆作用域与权限模型
```

**演进原则**：只加表，不改表。摘要与向量都是派生数据，不混进事实表。

---

# 9. 相关原则与决策

| 项 | 说明 |
|---|---|
| AP-006 / AP-036 | Conversation Context 与 Runtime Context 分离 |
| AP-007 | 一个 Node 只负责一种能力 |
| AP-008 | Node 之间禁止直接调用，只通过 AgentContext 共享 |
| ADR-001（本模块） | 历史存表，不建"记忆表" |
| ADR-002（本模块） | 会话懒创建 + 前端 UUID |
| ADR-003（本模块） | 用 Pipeline 节点接入，而非 Controller |
| ADR-004（本模块） | 历史放 AgentContext，Planner 只读 Context |
| ADR-005（本模块） | 窗口只截断、不摘要 |
| ADR-006（本模块） | 历史以文本段落注入，不伪装成 assistant 消息 |
| ADR-007（本模块） | 消息查询与窗口加载分离 |
| 全局 ADR-006 | 规划带参数契约、解析阶段校验 inputMapping |
