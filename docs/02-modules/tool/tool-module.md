# Tool Calling Design V1.0

> Status: Draft / Ready for Implementation
> Phase: Mini Agent Phase 5 — Tool Calling
> Design Goal: 完成第一版端到端 Tool Calling

---

## 1. 当前阶段目标

当前 Mini Agent 已经完成：

```text
User
  ↓
Conversation
  ↓
Short-term Memory
  ↓
Memory Persistence
  ↓
Context Window
  ↓
LLM
  ↓
Final Answer
```

当前进入：

```text
Phase 5 — Tool Calling
```

本阶段需要将系统升级为：

```text
User
  ↓
ContextWindow
  ↓
LLM
  ↓
Tool Call
  ↓
Tool
  ↓
Tool Result
  ↓
LLM
  ↓
Final Answer
```

第一版只解决一个问题：

> **让 LLM 能够决定调用一个 Tool，Java 程序执行 Tool，再把 ToolResult 返回给 LLM，由 LLM 生成最终回答。**

---

# 2. 本阶段明确不做什么

V1 不实现：

* Planner
* ExecutionPlan
* PlanStep
* Pipeline
* Reflection
* MCP
* Multi-Agent
* Workflow
* Tool 自动扫描
* Tool SPI
* Tool Plugin
* Tool 权限系统
* Tool 超时系统
* Tool 重试系统
* Tool 并发执行
* Tool 持久化
* Tool 市场
* Tool 动态加载

原因：

当前阶段的目标是验证最核心的 Tool Calling 链路。

避免为了一个 Tool 引入完整 Runtime。

---

# 3. 第一版 Tool

第一版使用一个 DCIM 场景 Tool：

```text
get_device_status
```

用途：

> 查询设备当前运行状态。

例如用户：

```text
帮我看看 CHILLER-001 现在怎么样？
```

LLM 判断需要调用：

```text
get_device_status
```

参数：

```json
{
  "deviceId": "CHILLER-001"
}
```

Tool 返回：

```json
{
  "deviceId": "CHILLER-001",
  "status": "RUNNING",
  "load": 78.5
}
```

然后系统把 Tool Result 交给 LLM。

LLM 最终回答：

```text
CHILLER-001 当前正在运行，负载为 78.5%。
```

---

# 4. 核心设计原则

## 4.1 LLM 只负责决定“是否调用工具”

LLM 不直接执行 Java 方法。

错误：

```text
LLM → Java Method
```

正确：

```text
LLM
 ↓
Tool Call
 ↓
ToolRequest
 ↓
ToolExecutor
 ↓
Tool
```

---

## 4.2 Tool 是真正的业务能力

Tool 负责：

```text
怎么查询设备
怎么计算
怎么调用接口
怎么访问数据库
```

例如：

```text
GetDeviceStatusTool
```

负责：

```text
根据 deviceId 查询设备状态
```

Tool Calling 层不应该知道具体业务实现。

---

## 4.3 ToolDefinition 和 Tool 分离

LLM 不需要知道 Java 类：

```java
GetDeviceStatusTool
```

LLM 只需要知道：

```text
这个工具叫什么
这个工具干什么
需要什么参数
```

因此：

```text
ToolDefinition
```

负责描述能力。

而：

```text
Tool
```

负责执行能力。

---

# 5. Tool 模型

## 5.1 Tool

Tool 是真正执行能力的抽象。

```java
public interface Tool {

    ToolDefinition getDefinition();

    ToolResult execute(Map<String, Object> arguments);
}
```

职责：

* 提供 ToolDefinition
* 接收实际参数
* 执行业务
* 返回 ToolResult

Tool 不负责：

* LLM
* Tool Call 解析
* Tool Registry
* Tool Request
* Agent Loop
* Prompt 拼接

---

# 6. ToolDefinition

ToolDefinition 是 Tool 的能力描述。

V1：

```java
public class ToolDefinition {

    private String code;

    private String name;

    private String description;

    private ToolType type;

    private String inputSchema;
}
```

---

## 6.1 code

工具唯一标识。

例如：

```text
get_device_status
```

要求：

* 全局唯一
* 创建后原则上不可修改
* 用于 ToolRegistry 定位 Tool

---

## 6.2 name

工具展示名称。

例如：

```text
Get Device Status
```

用于人类阅读。

---

## 6.3 description

工具能力描述。

这个字段非常重要。

它不是简单的：

```text
查询设备
```

而应该明确告诉 LLM：

```text
查询指定设备当前运行状态，包括设备状态和当前负载。
当用户需要了解某个设备当前是否运行、当前负载等实时状态时使用此工具。
```

ToolDefinition 本质上是：

> **告诉 LLM “什么时候应该使用我”。**

---

## 6.4 type

工具业务分类。

例如：

```java
public enum ToolType {

    QUERY,

    ACTION,

    CALCULATE,

    SEARCH
}
```

V1 不依赖 type 做执行逻辑。

它只是工具的业务语义分类。

---

## 6.5 inputSchema

描述 Tool 输入参数。

例如：

```json
{
  "type": "object",
  "properties": {
    "deviceId": {
      "type": "string",
      "description": "设备唯一标识"
    }
  },
  "required": [
    "deviceId"
  ]
}
```

V1 使用 JSON Schema 字符串。

暂时不实现完整 JSON Schema 校验器。

---

# 7. ToolRequest

ToolRequest 表示：

> **LLM 当前要求系统执行的一次 Tool 调用。**

```java
public class ToolRequest {

    private String toolCode;

    private Map<String, Object> arguments;
}
```

例如：

```json
{
  "toolCode": "get_device_status",
  "arguments": {
    "deviceId": "CHILLER-001"
  }
}
```

---

## 7.1 ToolRequest 和 Tool 的区别

ToolRequest：

```text
我要调用谁
传什么参数
```

Tool：

```text
具体怎么执行
```

所以：

```text
ToolRequest
    ↓
ToolExecutor
    ↓
Tool
```

---

# 8. ToolResult

V1 严格保持简单。

```java
public class ToolResult {

    private ToolResultStatus status;

    private Object result;
}
```

状态：

```java
public enum ToolResultStatus {

    SUCCESS,

    FAILED
}
```

---

## 8.1 成功

```json
{
  "status": "SUCCESS",
  "result": {
    "deviceId": "CHILLER-001",
    "status": "RUNNING",
    "load": 78.5
  }
}
```

---

## 8.2 失败

```json
{
  "status": "FAILED",
  "result": "Device CHILLER-001 not found"
}
```

V1 不增加：

```text
TIMEOUT
REJECTED
CANCELLED
RETRYING
```

这些属于后续 Runtime 能力。

---

# 9. ToolExecutor

ToolExecutor 是 Tool Calling 和 Tool 实现之间的执行边界。

```java
public interface ToolExecutor {

    ToolResult execute(ToolRequest request);
}
```

职责：

```text
ToolRequest
    ↓
找到对应 Tool
    ↓
执行 Tool
    ↓
返回 ToolResult
```

ToolExecutor 不包含业务逻辑。

错误：

```java
if ("get_device_status".equals(request.getToolCode())) {
    // 查询设备
}
```

正确：

```text
ToolExecutor
      ↓
ToolRegistry
      ↓
GetDeviceStatusTool
```

---

# 10. ToolRegistry

ToolRegistry 是 Tool 的统一管理入口。

V1 使用手动注册。

不做自动扫描。

---

## 10.1 Registry 数据结构

```java
public class ToolRegistry {

    private final Map<String, ToolDefinition> definitions;

    private final Map<String, Tool> tools;
}
```

Key：

```text
ToolDefinition.code
```

例如：

```text
get_device_status
```

---

## 10.2 Registry 能力

V1：

```java
public interface ToolRegistry {

    void register(Tool tool);

    Tool getTool(String code);

    ToolDefinition getDefinition(String code);

    List<ToolDefinition> getDefinitions();

    void remove(String code);
}
```

---

# 11. 为什么 Registry 保存两份 Map

使用：

```text
Map<String, ToolDefinition>
Map<String, Tool>
```

而不是只保存：

```text
Map<String, Tool>
```

因为两个对象承担不同职责。

LLM 只需要：

```text
ToolDefinition
```

不应该直接接触：

```text
Tool
```

例如：

```text
LLM
 ↓
ToolDefinition
```

而执行阶段：

```text
ToolRequest
 ↓
ToolRegistry
 ↓
Tool
```

所以 Registry 同时承担：

```text
能力描述管理
+
能力执行对象管理
```

---

# 12. ToolRegistry V1 注册方式

V1：

```java
ToolRegistry registry = new DefaultToolRegistry();

registry.register(
    new GetDeviceStatusTool()
);
```

暂时不使用：

```java
@Component
```

自动注册。

也不实现：

```text
Spring 扫描
SPI
插件
动态加载
```

因为第一版的目标是：

> **先把 Tool Calling 跑通。**

以后再解决：

> Tool 数量变多以后，如何自动发现和注册？

---

# 13. LLM Tool Definition

LLM 请求不能只发送：

```text
messages
```

还需要发送：

```text
tools
```

逻辑：

```text
ContextWindow
      ↓
messages

ToolRegistry
      ↓
ToolDefinitions
      ↓
LLM Request
```

最终：

```text
LLM Request
├── messages
└── tools
```

---

# 14. LLM 看到的 Tool

例如：

```json
{
  "type": "function",
  "function": {
    "name": "get_device_status",
    "description": "查询指定设备当前运行状态，包括设备状态和当前负载。当用户需要了解某个设备当前状态时使用。",
    "parameters": {
      "type": "object",
      "properties": {
        "deviceId": {
          "type": "string",
          "description": "设备唯一标识"
        }
      },
      "required": [
        "deviceId"
      ]
    }
  }
}
```

注意：

LLM 看到的是：

```text
ToolDefinition
```

而不是 Java Tool。

---

# 15. LLM Response

LLM 不一定直接返回：

```text
content
```

它可能返回：

```text
tool_calls
```

例如：

```json
{
  "choices": [
    {
      "message": {
        "role": "assistant",
        "content": null,
        "tool_calls": [
          {
            "id": "call_001",
            "type": "function",
            "function": {
              "name": "get_device_status",
              "arguments": "{\"deviceId\":\"CHILLER-001\"}"
            }
          }
        ]
      }
    }
  ]
}
```

因此系统必须能够识别：

```text
普通回答
```

和：

```text
Tool Call
```

---

# 16. LLM Response 模型调整

当前 LLM Response 如果只有：

```java
content
```

需要扩展为能够表达：

```text
文本回答
+
Tool Call
```

例如：

```java
public class LlmResponse {

    private String content;

    private List<ToolCall> toolCalls;
}
```

ToolCall：

```java
public class ToolCall {

    private String id;

    private String toolCode;

    private String arguments;
}
```

这里的：

```java
arguments
```

第一版保留原始 JSON 字符串。

后续再转换：

```text
String
 ↓
Map<String,Object>
```

---

# 17. Tool Calling 主流程

核心流程：

```text
                    ┌──────────────┐
                    │     User     │
                    └──────┬───────┘
                           ↓
                  ┌─────────────────┐
                  │ ContextWindow   │
                  └────────┬────────┘
                           ↓
                  ┌─────────────────┐
                  │      LLM        │
                  │ messages+tools  │
                  └────────┬────────┘
                           ↓
                    Tool Call?
                     /          \
                   No            Yes
                   ↓              ↓
              Final Answer    ToolRequest
                                  ↓
                            ToolExecutor
                                  ↓
                             ToolRegistry
                                  ↓
                                Tool
                                  ↓
                             ToolResult
                                  ↓
                              LLM Request
                                  ↓
                             Final Answer
```

---

# 18. Tool Calling 的关键变化

原来的：

```text
User
 ↓
ContextWindow
 ↓
LLM
 ↓
Answer
```

变成：

```text
User
 ↓
ContextWindow
 ↓
LLM
 ↓
判断
 ├── 不需要 Tool → Answer
 │
 └── 需要 Tool
        ↓
     ToolCall
        ↓
   ToolExecutor
        ↓
      Tool
        ↓
    ToolResult
        ↓
       LLM
        ↓
      Answer
```

这实际上已经开始出现：

> **Agent Loop 的雏形。**

但是当前阶段暂时不要把它抽象成 Agent Loop。

---

# 19. 为什么暂时不叫 Agent Loop

因为当前我们只是实现：

```text
LLM
 ↓
Tool
 ↓
LLM
```

以后真正的 Agent Loop 会进一步处理：

```text
LLM
 ↓
Decision
 ↓
Tool
 ↓
Observation
 ↓
LLM
 ↓
Decision
 ↓
Tool
 ↓
Observation
 ↓
...
```

包括：

* 多轮 Tool Call
* 多 Tool
* 停止条件
* 最大循环次数
* 错误恢复
* 状态管理

这些属于后面的：

```text
Phase 8 Agent Loop
```

所以当前阶段：

> **先让一次 Tool Calling 跑通。**

---

# 20. Conversation / Memory 的处理

Tool Calling 过程中，Tool Call 和 Tool Result 也必须进入 LLM 对话上下文。

例如：

```text
User:
帮我看看 CHILLER-001
```

LLM：

```text
ToolCall:
get_device_status
{
    "deviceId": "CHILLER-001"
}
```

Tool：

```text
ToolResult:
{
    "deviceId": "CHILLER-001",
    "status": "RUNNING",
    "load": 78.5
}
```

LLM：

```text
CHILLER-001 当前正在运行，负载 78.5%。
```

因此最终上下文实际上变成：

```text
system
user
assistant(tool_call)
tool(tool_result)
assistant(final_answer)
```

---

# 21. 当前 Memory 模型的扩展

当前项目已经存在：

```text
system
user
assistant
```

Tool Calling 后需要能够表达：

```text
tool call
tool result
```

因此需要扩展 Message Role。

V1：

```java
public enum MessageRole {

    SYSTEM,

    USER,

    ASSISTANT,

    TOOL
}
```

如果当前 LLM Provider 对 Tool Call 有独立的数据结构，则 Provider Adapter 负责转换。

不要让业务层直接依赖 OpenAI SDK 的对象。

---

# 22. Provider Adapter 边界

当前项目已有：

```text
LlmClient
```

继续保持：

```text
业务层
   ↓
LlmClient
   ↓
OpenAI-Compatible Adapter
   ↓
LLM Provider
```

Tool Calling 不应该导致业务层直接出现：

```java
OpenAiChatRequest
OpenAiToolCall
OpenAiMessage
```

这些 Provider 类型。

---

# 23. LlmClient 能力

当前：

```java
chat(messages)
```

需要演进为能够支持：

```java
chat(
    messages,
    tools
)
```

例如：

```java
LlmResponse chat(
    List<LlmMessage> messages,
    List<ToolDefinition> tools
);
```

V1 可以保留兼容方法：

```java
LlmResponse chat(List<LlmMessage> messages);
```

内部：

```java
chat(messages, Collections.emptyList());
```

---

# 24. Tool Calling Service

当前阶段需要一个非常薄的协调层。

例如：

```java
public class ToolCallingService {

    private final LlmClient llmClient;

    private final ToolRegistry toolRegistry;

    private final ToolExecutor toolExecutor;
}
```

职责：

```text
准备 Context
    ↓
获取 ToolDefinition
    ↓
调用 LLM
    ↓
判断 Tool Call
    ↓
构造 ToolRequest
    ↓
执行 Tool
    ↓
把 ToolResult 加回消息
    ↓
再次调用 LLM
    ↓
返回最终结果
```

注意：

这个 Service 是：

> **当前 Phase 5 的临时业务协调层。**

暂时不要抽象成 Runtime。

---

# 25. ToolCallingService 核心伪代码

```java
public String execute(...) {

    List<LlmMessage> messages = contextWindow.build(...);

    List<ToolDefinition> definitions =
        toolRegistry.getDefinitions();

    LlmResponse response =
        llmClient.chat(messages, definitions);

    if (!response.hasToolCalls()) {
        return response.getContent();
    }

    for (ToolCall toolCall : response.getToolCalls()) {

        ToolRequest request =
            convert(toolCall);

        ToolResult result =
            toolExecutor.execute(request);

        messages.add(
            createToolCallMessage(toolCall)
        );

        messages.add(
            createToolResultMessage(toolCall, result)
        );
    }

    LlmResponse finalResponse =
        llmClient.chat(messages, definitions);

    return finalResponse.getContent();
}
```

---

# 26. 第一版只支持一次 Tool Call

V1：

```text
LLM
 ↓
1个 Tool Call
 ↓
Tool
 ↓
ToolResult
 ↓
LLM
 ↓
Answer
```

暂时不处理：

```text
Tool A
 ↓
Tool B
 ↓
Tool C
```

也不处理：

```text
一次返回多个 Tool Call
```

等真正遇到需求以后再扩展。

---

# 27. GetDeviceStatusTool

第一版 Tool：

```java
public class GetDeviceStatusTool implements Tool {
```

Definition：

```text
code:
get_device_status

name:
Get Device Status

type:
QUERY
```

description：

```text
查询指定设备当前运行状态，包括设备状态和当前负载。
当用户需要了解某个设备当前运行状态时使用。
```

inputSchema：

```json
{
  "type": "object",
  "properties": {
    "deviceId": {
      "type": "string",
      "description": "设备唯一标识"
    }
  },
  "required": [
    "deviceId"
  ]
}
```

---

# 28. Tool 第一版可以使用 Mock 数据

当前目标不是实现完整 DCIM。

因此可以先：

```java
Map<String, DeviceStatus> mockData;
```

例如：

```text
CHILLER-001
RUNNING
78.5

CHILLER-002
STOPPED
0

CHILLER-003
RUNNING
65.2
```

这样可以快速验证：

```text
LLM
 ↓
Tool Call
 ↓
Java Tool
 ↓
ToolResult
 ↓
LLM
```

等链路稳定后，再替换成：

```text
Database
```

或者：

```text
DCIM API
```

---

# 29. Controller 不直接调用 Tool

不要：

```text
Controller
 ↓
GetDeviceStatusTool
```

Controller 只负责：

```text
HTTP Request
 ↓
ToolCallingService
```

保持：

```text
Controller
    ↓
Application Service
    ↓
Tool Calling
    ↓
LLM / Tool
```

---

# 30. 推荐代码结构

根据当前项目结构调整，但逻辑上建议：

```text
agent/
├── llm/
│   ├── LlmClient
│   ├── LlmMessage
│   ├── LlmResponse
│   └── ...
│
├── tool/
│   ├── Tool
│   ├── ToolDefinition
│   ├── ToolType
│   ├── ToolRequest
│   ├── ToolResult
│   ├── ToolResultStatus
│   ├── ToolRegistry
│   ├── DefaultToolRegistry
│   ├── ToolExecutor
│   └── DefaultToolExecutor
│
├── tool/
│   └── builtin/
│       └── GetDeviceStatusTool
│
└── conversation/
    └── ...
```

具体 package 名称以当前项目实际结构为准。

不要为了符合这个目录而大规模重构现有项目。

---

# 31. Bean / Spring 使用策略

V1 可以使用 Spring 管理：

```text
ToolCallingService
LlmClient
ToolExecutor
ToolRegistry
```

但是 Tool 的：

```text
自动发现
自动注册
```

暂时不做。

可以：

```java
@Bean
public ToolRegistry toolRegistry() {

    DefaultToolRegistry registry =
        new DefaultToolRegistry();

    registry.register(
        new GetDeviceStatusTool()
    );

    return registry;
}
```

或者由配置类完成手动注册。

核心要求：

> **注册必须显式发生。**

---

# 32. V1 错误处理

最小错误链路：

```text
Tool 不存在
    ↓
ToolResult(FAILED)

参数错误
    ↓
ToolResult(FAILED)

Tool 执行异常
    ↓
ToolResult(FAILED)
```

例如：

```json
{
  "status": "FAILED",
  "result": "Tool not found: xxx"
}
```

不要在 V1 加：

```text
RetryPolicy
TimeoutPolicy
CircuitBreaker
```

---

# 33. Tool Calling 成功标准

完成以后必须至少通过以下场景。

### Case 1：不需要 Tool

用户：

```text
你好
```

流程：

```text
User
 ↓
LLM
 ↓
Final Answer
```

---

### Case 2：需要 Tool

用户：

```text
CHILLER-001 当前状态怎么样？
```

流程：

```text
User
 ↓
LLM
 ↓
ToolCall
 ↓
get_device_status
 ↓
ToolResult
 ↓
LLM
 ↓
Final Answer
```

最终：

```text
CHILLER-001 当前正在运行，负载为 78.5%。
```

---

### Case 3：Tool 不存在

模拟：

```text
unknown_tool
```

必须：

```text
ToolResult
status = FAILED
```

不能直接：

```text
NullPointerException
```

---

### Case 4：Tool 参数错误

例如：

```json
{}
```

Tool 应返回：

```text
FAILED
```

---

# 34. V1 完成后的架构

最终形成：

```text
                       ┌───────────────┐
                       │     User      │
                       └───────┬───────┘
                               ↓
                       ┌───────────────┐
                       │ Conversation  │
                       └───────┬───────┘
                               ↓
                       ┌───────────────┐
                       │ ContextWindow │
                       └───────┬───────┘
                               ↓
                    ┌─────────────────────┐
                    │      LlmClient      │
                    │                     │
                    │ messages + tools    │
                    └──────────┬──────────┘
                               ↓
                             LLM
                               ↓
                       ┌───────┴───────┐
                       │               │
                   Final Answer     ToolCall
                                       ↓
                                ToolRequest
                                       ↓
                                ToolExecutor
                                       ↓
                                ToolRegistry
                                       ↓
                                    Tool
                                       ↓
                                  ToolResult
                                       ↓
                                Tool Message
                                       ↓
                                    LLM
                                       ↓
                                Final Answer
```

---

# 35. 本阶段真正要理解的架构变化

Tool Calling 的核心不是：

> “给 LLM 加几个函数。”

真正发生的是：

```text
LLM
```

从原来的：

```text
只负责生成文本
```

变成：

```text
负责进行能力选择
```

而 Java 系统负责：

```text
能力管理
+
能力执行
+
执行结果反馈
```

所以：

```text
LLM = Decision Maker

ToolDefinition = Capability Description

ToolRequest = Invocation Intent

ToolRegistry = Capability Management

ToolExecutor = Execution Boundary

Tool = Business Capability

ToolResult = Observation
```

这几个对象共同构成第一版 Tool Calling。

---

# 36. 后续演进路线

完成 V1 后，不立即全部实现，而是按照实际问题继续演进：

```text
Phase 5.1
单 Tool Java 执行
        ↓
Phase 5.2
Tool 模型
        ↓
Phase 5.3
ToolDefinition → LLM
        ↓
Phase 5.4
ToolCall → ToolRequest
        ↓
Phase 5.5
ToolRegistry + ToolExecutor
        ↓
Phase 5.6
ToolResult → LLM
        ↓
       V1
        ↓
Phase 6
Multiple Tools
        ↓
Phase 7
Agent Loop
        ↓
Phase 8
Reflection
        ↓
最终重新抽象
Mini Agent Runtime
```

---

# 37. Vibe Coding 约束

AI 实现本阶段代码时必须遵守：

### 必须

1. 先阅读当前项目代码。
2. 保留现有 ContextWindow / Conversation / Memory 架构。
3. Tool Calling 在现有架构上增量实现。
4. Tool 使用明确接口。
5. ToolDefinition 与 Tool 分离。
6. ToolRequest 与 ToolResult 独立。
7. Tool 必须经过 ToolRegistry / ToolExecutor 执行。
8. 第一版 Tool 使用手动注册。
9. 第一版只实现一个 `get_device_status`。
10. 必须有端到端测试。

### 禁止

1. 不重构整个 Runtime。
2. 不重新实现 Planner。
3. 不引入 ExecutionPlan。
4. 不引入 Pipeline。
5. 不实现 Reflection。
6. 不实现 MCP。
7. 不引入 Spring AI。
8. 不引入 LangChain4j Tool Calling。
9. 不实现 Tool 自动扫描。
10. 不为了未来需求增加大量抽象。

---

# 38. Definition of Done

本阶段只有当下面链路真实跑通才算完成：

```text
HTTP Request
     ↓
Conversation
     ↓
ContextWindow
     ↓
LlmClient
     ↓
LLM
     ↓
ToolCall
     ↓
ToolRequest
     ↓
ToolExecutor
     ↓
ToolRegistry
     ↓
GetDeviceStatusTool
     ↓
ToolResult
     ↓
LlmClient
     ↓
LLM
     ↓
Final Answer
```

并且能够证明：

```text
① 普通问题可以正常回答

② LLM 可以发现 get_device_status

③ LLM 可以产生 ToolCall

④ Java 可以解析 ToolCall

⑤ Java 可以找到 Tool

⑥ Tool 可以执行

⑦ ToolResult 可以产生

⑧ ToolResult 可以重新进入 LLM Context

⑨ LLM 可以根据 ToolResult 生成最终答案
```

到这里，**Tool Calling V1 才算真正完成。**
