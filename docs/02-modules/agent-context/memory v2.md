下一步不是继续加 Agent、Tool、Reflection，而是把刚才的短期记忆模型真正落到数据库。

而且你现在代码里已经有一个非常好的基础：LlmMessage 已经负责把 Memory.Message 转成 LLM 消息，Controller 也已经按照：

用户消息 → Memory
        → 读取历史
        → LLM
        → Assistant消息 → Memory

这个流程工作。

一、这一阶段我们真正要解决什么问题？

现在的 Memory 大概是：

Map<String, List<Message>>

它的问题很明显：

程序启动
   ↓
内存创建
   ↓
用户聊天
   ↓
Memory 保存
   ↓
程序重启
   ↓
全部消失 ❌

所以我们现在解决的是：

让 Conversation（对话）和 Message（消息）从“运行时数据”变成“持久化数据”。

也就是说：

                ┌──────────────┐
用户 ─────────→ │ Conversation │
                └──────┬───────┘
                       │
                       ↓
                ┌──────────────┐
                │   Message    │
                └──────┬───────┘
                       │
                       ↓
                    MySQL
二、先不要上 Redis

这一点我建议你现在明确下来。

虽然项目已经有 Redis 依赖，甚至以后 Agent Memory 很可能会使用 Redis，但是这一阶段先 MySQL。

因为你现在学习的重点不是：

“怎么把数据存到 Redis？”

而是：

我到底应该持久化什么数据？数据之间是什么关系？

这对后面做企业级 Agent 非常重要。

三、数据库先设计两张表

我建议 V2 只设计：

conversation
message

关系：

Conversation
     1
     │
     │
     N
   Message

例如：

conversation
id	conversation_id	user_id	agent_id	title	created_at
1	c1001	u001	a001	Java学习	...
2	c1002	u001	a001	Redis问题	...
message
id	conversation_id	role	content	created_at
1	c1001	user	我叫张三	...
2	c1001	assistant	你好张三	...
3	c1001	user	我叫什么？	...
4	c1001	assistant	你叫张三	...

这样就非常清楚了。

四、为什么一定要分 Conversation 和 Message？

这是这一阶段你应该重点理解的设计。

如果只有：

message

当然也能做。

但是以后你会发现：

一个用户
  ↓
多个对话
  ↓
每个对话
  ↓
很多消息

所以：

User
 │
 ├── Conversation A
 │       ├── Message
 │       ├── Message
 │       └── Message
 │
 └── Conversation B
         ├── Message
         └── Message

Conversation 是一次对话的容器。

Message 是对话里的具体内容。

这个模型以后可以自然扩展：

Conversation
├── title
├── userId
├── agentId
├── createdAt
├── updatedAt
└── messages
五、Message 目前不要设计得太复杂

你现在的：

@Data
@NoArgsConstructor
@AllArgsConstructor
public class Message {

    private String role;

    private String content;
}

非常适合 V1。

V2 持久化以后，我们只增加数据库真正需要的信息：

public class Message {

    private Long id;

    private String conversationId;

    private String role;

    private String content;

    private LocalDateTime createdAt;
}

暂时不要增加：

tokenCount
embedding
vector
toolCall
metadata
parentMessageId
messageType
...

这些以后真的需要再加。

六、Conversation 也建立一个领域对象

例如：

@Data
public class Conversation {

    private Long id;

    private String conversationId;

    private Long userId;

    private Long agentId;

    private String title;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}

这里有一个非常重要的概念：

数据库主键 id

和：

业务 conversationId

不是一个东西。

例如：

id = 37

conversationId = "conv_01J..."

数据库内部可以用：

id

作为主键。

系统对外则使用：

conversationId

作为业务标识。

七、Memory 的职责也要发生变化

这是这一阶段最关键的架构变化。

之前：

ConversationMemory
      ↓
Map
      ↓
内存

以后：

ConversationMemory
      ↓
Repository / Mapper
      ↓
MySQL

也就是说：

Memory 不应该关心 MySQL。

Memory 只关心：

我要保存消息
我要查询消息
我要创建会话
我要清空会话

例如：

public interface ConversationMemory {

    void addUserMessage(String conversationId, String content);

    void addAssistantMessage(String conversationId, String content);

    List<Message> getMessages(String conversationId);

    void clear(String conversationId);
}

底层：

ConversationMemory
        ↓
MessageMapper
        ↓
MySQL

这样以后如果换成 Redis：

ConversationMemory
        ↓
Redis

上层代码甚至不需要知道。

八、但这里我要让你注意一个问题

你现在代码的 Controller 已经直接：

memory.addUserMessage(...)

然后：

memory.getMessages(...)

然后：

memory.addAssistantMessage(...)

这个调用顺序是正确的。

所以我们不要为了“架构漂亮”把 Controller 再拆十层。

这一阶段可以简单演进：

RuntimeController
      ↓
ConversationMemory
      ↓
MessageMapper
      ↓
MySQL

够了。

不要现在搞：

Controller
 ↓
Runtime
 ↓
MemoryManager
 ↓
MemoryService
 ↓
MemoryRepository
 ↓
PersistenceAdapter
 ↓
StorageStrategy
 ↓
...

那就是又走回我们之前的问题了。

九、V2 的完整执行流程

最终一次请求应该变成：

用户：
“我叫什么？”
        │
        ↓
RuntimeController
        │
        ↓
ConversationMemory
        │
        ├── 查询 conversation
        │
        ├── 查询历史 message
        │
        ↓
历史：
user：我叫张三
assistant：你好张三
user：我叫什么？
        │
        ↓
LlmMessage.fromMessages()
        │
        ↓
LLM
        │
        ↓
assistant：
“你叫张三”
        │
        ↓
ConversationMemory
        │
        ↓
INSERT message

最终数据库：

conversation
    c1001
       │
       ├── 我叫张三
       ├── 你好张三
       ├── 我叫什么？
       └── 你叫张三
十、然后测试“持久化”真正是否成功

这个测试非常重要。

第一次启动

发送：

conversationId = c1001

我叫张三

然后：

你叫什么？

模型应该知道。

然后把 Spring Boot 停掉

彻底停止：

Application stopped
再重新启动

继续使用：

conversationId = c1001

发送：

我叫什么？

如果还能回答：

你叫张三

那么：

我们的 Memory Persistence（记忆持久化）真正完成了。

这才是这一阶段最核心的验收标准。

十一、这一阶段我们暂时不做这些

先把边界锁死：

❌ Redis Memory
❌ 向量数据库
❌ RAG
❌ 长期记忆
❌ 用户画像
❌ Memory Summary
❌ 自动压缩上下文
❌ Embedding
❌ Tool Memory
❌ Reflection
❌ MCP

我们只完成：

短期记忆
   ↓
MySQL持久化
   ↓
程序重启后还能恢复