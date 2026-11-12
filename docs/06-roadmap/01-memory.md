# M1 · Memory 里程碑拆解

> 归属：[PRD](../PRD.md) 里程碑 M1　|　时间盒：2-3 天　|　状态：待开始
> 目标：做出最小可运行闭环——**最近 N 轮窗口 + 消息落库 + 注入 Planner 提示词**

---

## 一、范围

### 做

1. 会话与消息落库（MySQL）
2. 读取最近 N 条消息，组装为上下文窗口
3. 窗口写入 `AgentContext`，由 `LlmPlanner` 注入提示词
4. 提供消息查询接口，便于验证与后续前端使用

### 不做

- 摘要压缩、重要性评分
- 向量检索 / 语义召回
- 跨用户、跨 Agent 的共享记忆
- 消息的编辑、删除、归档

---

## 二、关键设计决策

| 决策 | 选择 | 理由 |
|---|---|---|
| 存储 | MySQL（复用现有库） | 与 `agent` 表一致，不引入 Redis 的运维复杂度 |
| 接入方式 | 两个 PipelineNode（`@Order(0)` / `@Order(3)`） | 遵守「Pipeline 是唯一执行入口」，新能力以节点扩展 |
| 历史如何传给 Planner | `AgentContext.conversationHistory`（`ConversationTurn` 值对象） | Planner 只读 Context，不直接依赖 Memory 模块，保持单向依赖 |
| 窗口策略 | 最近 N 条消息（默认 10，可配置） | 1.5B 本地模型上下文有限，先做截断不做摘要 |
| 无 conversationId | 全链路跳过记忆逻辑 | 兼容现有单轮调用与测试 |
| assistant 消息内容 | `RuntimeResult.data` 为字符串则直存，否则 JSON 序列化；为空则用 `message` | 最小实现，不引入新的摘要调用 |

### 依赖方向

```text
memory ──> agent.domain（ConversationTurn / AgentContext）
planner ──> agent.domain（只读 conversationHistory）
runtime ──> pipeline（按 @Order 装配节点）
```

Memory 不反向依赖 planner / runtime，避免循环。

---

## 三、数据模型

```sql
CREATE TABLE IF NOT EXISTS conversation (
    id          VARCHAR(64) PRIMARY KEY COMMENT '会话ID（前端生成 UUID）',
    agent_id    BIGINT       DEFAULT NULL COMMENT 'Agent ID',
    user_id     VARCHAR(64)  DEFAULT NULL COMMENT '用户标识',
    title       VARCHAR(200) DEFAULT NULL COMMENT '会话标题',
    create_time DATETIME     DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='会话';

CREATE TABLE IF NOT EXISTS chat_message (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    conversation_id VARCHAR(64)  NOT NULL COMMENT '会话ID',
    role            VARCHAR(16)  NOT NULL COMMENT 'user / assistant / system',
    content         MEDIUMTEXT   NOT NULL COMMENT '消息内容',
    trace_id        VARCHAR(64)  DEFAULT NULL COMMENT '关联执行 traceId',
    create_time     DATETIME     DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_conv_time (conversation_id, create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='会话消息';
```

---

## 四、执行流程

```text
POST /api/runtime/execute (conversationId = conv-1)
  → RuntimeController 组装 AgentContext
  → Pipeline
       MemoryLoadNode  @Order(0)
         ├ conversationId 为空 → skip
         ├ 查询最近 N 条消息（时间正序）
         └ context.setConversationHistory(turns)
       PlannerNode     @Order(1)
         └ LlmPlanner：把历史拼进 user prompt
       ExecutorNode    @Order(2)
       MemoryPersistNode @Order(3)
         ├ upsert conversation
         ├ insert user 消息（context.userInput）
         └ insert assistant 消息（result.data / message）
```

> 已知取舍：user 消息在执行结束后才落库，若执行在 `MemoryPersistNode` 之前抛异常，该轮用户消息会丢失。最小版接受此限制，后续可改为「Load 节点先落 user，Persist 节点只落 assistant」。

---

## 五、任务拆解

| 编号 | 任务 | 产出 | 验收 | 预估 |
|---|---|---|---|---|
| **M1-1** ✅ | 数据模型与建表 | `schema.sql` 两张表；`Conversation` / `ChatMessage` 实体；Mapper；Repository | 应用启动不报错；Repository 单测通过（mock mapper） | 0.5d |
| **M1-2** ✅ | MemoryService | `appendUserMessage` / `appendAssistantMessage` / `loadWindow(conversationId, size)`；`app.memory.window-size` 配置 | 窗口裁剪正确：超过 N 条只返回最近 N 条且顺序为正序 | 0.5d |
| **M1-3** ✅ | 上下文承载 | `ConversationTurn(role, content)`；`AgentContext.conversationHistory`（默认空列表） | 不破坏现有测试 | 0.2d |
| **M1-4** ✅ | MemoryLoadNode | `@Order(0)`，加载窗口写入 Context；conversationId 为空时跳过 | 节点单测：有/无 conversationId 两条路径 | 0.3d |
| **M1-5** ✅ | MemoryPersistNode | `@Order(3)`，upsert 会话 + 落 user/assistant 消息 | 节点单测：成功/失败结果均能落库；无 conversationId 不落库 | 0.4d |
| **M1-6** ✅ | Planner 注入历史 | `LlmPlanner` 读取 `conversationHistory` 拼进 user prompt；`app.llm.history-max-chars` 控制字符预算 | FakeLlmClient 断言：第二轮 prompt 含第一轮问答；超预算丢弃最旧；有/无历史行为可区分 | 0.5d |
| **M1-7** ✅ | 消息查询接口 | `ConversationController` + `ChatMessageVO`；`MemoryService.listMessages` | 接口按时间正序返回；limit 默认 50 / 上限 200；会话不存在返回空数组 | 0.3d |
| **M1-8** ✅ | 文档与 ADR | `docs/02-modules/memory/memory.md` + `memory-adr.md`（ADR-001~008）；更新 `目录和功能.md` 与 `总文.md` | 文档与实现一致；决策取舍可回溯 | 0.2d |

合计约 **2.9 天**，与 PRD 时间盒一致。

---

## 六、验收清单

- [x] 连续两轮请求：第二次 LLM prompt 包含第一轮 user/assistant 内容
- [x] 消息表可查到 user 与 assistant 记录，且 `trace_id` 与执行一致
- [x] 窗口配置为 N 时，只带最近 N 条，顺序为正序
- [x] `conversationId` 为空时，行为与改造前完全一致（不落库、不注入）
- [x] 消息查询接口按时间正序返回，`content` 为完整结论（不截断）
- [x] 全量测试通过，CI 全绿（104 用例；run 43231669582 后端/前端均通过）
- [ ] 能用 1 分钟讲清：为什么用 Node 接入、为什么历史放 Context、窗口为什么不做摘要

---

## 七、风险与应对

| 风险 | 影响 | 应对 |
|---|---|---|
| 1.5B 模型长上下文变慢 | 单次执行时间上升 | 窗口默认 10；必要时对单条消息截断 |
| 测试依赖 MySQL | CI 无法跑 | Service/Node 测试全部 mock Repository，不连库 |
| 消息重复写入 | 重试/重复请求导致重复记录 | 最小版不处理，记录为已知限制；后续用 traceId 去重 |
| 历史污染 Planner | 旧上下文干扰当前计划 | 窗口只取最近 N 条；提示词中明确「以下是历史对话」 |
| 表结构变更 | 已存在库需迁移 | `schema.sql` 使用 `CREATE TABLE IF NOT EXISTS`，手工执行即可 |
