V1 Memory 构建方案



目标只有一个：



让同一个 conversationId 的多轮对话能够被 LLM 感知。



暂时不做 Redis、MySQL、向量数据库、RAG、长期记忆。



一、最终要形成的结构



你现在项目已经有：



miniaagent

├── agent

├── llm

├── runtime

├── planner

├── tool

├── reflection

├── memory

└── ...



所以我们直接利用已经存在的：



memory



构建：



memory

├── ConversationMemory.java

└── Message.java



暂时只需要这两个核心类。



二、Message：一条消息



先定义最基础的数据结构。



public class Message {



&#x20;   /\*\*

&#x20;    \* 消息角色

&#x20;    \*/

&#x20;   private String role;



&#x20;   /\*\*

&#x20;    \* 消息内容

&#x20;    \*/

&#x20;   private String content;

}



角色先只支持：



user

assistant



暂时甚至不需要搞：



enum MessageRole



因为我们现在的目标是先把功能跑通。



三、ConversationMemory：记忆本体



核心：



public class ConversationMemory {



&#x20;   private final Map<String, List<Message>> conversations

&#x20;           = new ConcurrentHashMap<>();

}



数据结构：



conversationId

&#x20;      ↓

List<Message>



例如：



1001

&#x20;↓

\[

&#x20; user: 我叫张三

&#x20; assistant: 你好张三

&#x20; user: 我叫什么

&#x20; assistant: 你叫张三

]



另一个：



1002

&#x20;↓

\[

&#x20; user: 我叫李四

&#x20; assistant: 你好李四

]



两个人的记忆完全隔离。



四、核心方法



我建议 V1 只提供这几个方法：



public void addUserMessage(

&#x20;       String conversationId,

&#x20;       String content

)

public void addAssistantMessage(

&#x20;       String conversationId,

&#x20;       String content

)

public List<Message> getMessages(

&#x20;       String conversationId

)

public void clear(

&#x20;       String conversationId

)



也就是：



ConversationMemory

│

├── addUserMessage()

├── addAssistantMessage()

├── getMessages()

└── clear()



不要再继续加。



五、为什么这里用 computeIfAbsent



例如：



private List<Message> getOrCreateMessages(String conversationId) {



&#x20;   return conversations.computeIfAbsent(

&#x20;           conversationId,

&#x20;           key -> new ArrayList<>()

&#x20;   );

}



第一次：



1001 不存在

&#x20;  ↓

创建 ArrayList

&#x20;  ↓

放入 Map

&#x20;  ↓

返回 List



第二次：



1001 已存在

&#x20;  ↓

直接返回原来的 List



这正好对应你刚才自己选择的 C。



六、真正的核心：修改 LLM 调用流程



现在你的 RuntimeController 是：



User Input

&#x20;   ↓

chatWithLlm()

&#x20;   ↓

llmClient.chat()

&#x20;   ↓

返回



我们要改成：



User Input

&#x20;   ↓

Memory.addUserMessage()

&#x20;   ↓

Memory.getMessages()

&#x20;   ↓

LLM

&#x20;   ↓

Assistant Response

&#x20;   ↓

Memory.addAssistantMessage()

&#x20;   ↓

返回

七、但是这里有一个需要特别注意的地方



你现在 LlmClient 已经有：



chat(List<LlmMessage> messages)



所以不要重新设计 LlmClient。



我们只需要把：



Message



转换成：



LlmMessage



也就是说：



ConversationMemory

&#x20;       ↓

List<Message>

&#x20;       ↓

转换

&#x20;       ↓

List<LlmMessage>

&#x20;       ↓

LlmClient



这样可以保持：



Memory



和：



LLM



两个模块解耦。



八、最终 V1 流程



完整流程会变成：



&#x20;                   ┌───────────────┐

&#x20;                   │ Conversation  │

&#x20;                   │    Memory     │

&#x20;                   └───────┬───────┘

&#x20;                           │

&#x20;                   conversationId

&#x20;                           │

&#x20;                           ↓

User ───────→ addUserMessage()

&#x20;                           │

&#x20;                           ↓

&#x20;                   getMessages()

&#x20;                           │

&#x20;                           ↓

&#x20;                   List<Message>

&#x20;                           │

&#x20;                           ↓

&#x20;                   转换 LlmMessage

&#x20;                           │

&#x20;                           ↓

&#x20;                       LlmClient

&#x20;                           │

&#x20;                           ↓

&#x20;                          LLM

&#x20;                           │

&#x20;                           ↓

&#x20;                       assistant

&#x20;                           │

&#x20;                           ↓

&#x20;               addAssistantMessage()

&#x20;                           │

&#x20;                           ↓

&#x20;                        Response

九、我们这次不改 AgentContext



这是我特别建议你注意的。



你现在已经有：



private String conversationId;



这个字段刚好就是 Memory 的索引。



所以：



AgentContext

&#x20;    │

&#x20;    └── conversationId

&#x20;             ↓

&#x20;      ConversationMemory



但是：



不要把 List<Message> 塞进 AgentContext。



因为：



AgentContext



负责的是：



当前 Agent 执行过程。



而：



ConversationMemory



负责：



对话历史。



这两个职责现在应该保持分离。



十、V1 完成后的测试



我们一定要做一个最简单的验收。



第一次请求

conversationId = 1001



我叫张三



模型：



你好张三



Memory：



1001

├── user      我叫张三

└── assistant 你好张三

第二次请求

conversationId = 1001



我叫什么？



发送给 LLM：



user      我叫张三

assistant 你好张三

user      我叫什么？



模型应该：



你叫张三。



Memory：



1001

├── user      我叫张三

├── assistant 你好张三

├── user      我叫什么？

└── assistant 你叫张三。

再测试一个新的会话

conversationId = 1002



我叫什么？



应该不知道张三是谁。



这一步非常重要，因为它验证了：



conversationId



真的起到了记忆隔离作用。



十一、这次的代码改动控制在很小范围



我建议我们最终只动：



新增：



memory/

├── ConversationMemory.java

└── Message.java



修改：



RuntimeController.java



可能需要根据你现有 LlmMessage 的定义调整一个转换方法。



其他东西全部不碰：



Planner       ❌

ExecutionPlan ❌

Pipeline      ❌

Tool          ❌

Reflection    ❌

MCP           ❌

Redis         ❌

MySQL         ❌

RAG           ❌

