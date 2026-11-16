# ADR-008：回答改为模型流式直出，不再有「报告」形态

- 状态：已采纳
- 日期：2026-11-16
- 相关：ADR-004（AgentContext）、ADR-005（工具选择）、ADR-007（作答节点）

## 背景

ADR-007 补上了「模型作答」这个环节，但回答仍然只有一种形态：**工具拼出来的那份报告文本**。

链路里四处都绑在这个假设上：

```text
GenerateReportTool 拼 12 行模板
  → DefaultPipeline 把最后一步输出当 result.data
    → ResponderNode 的「用户要报告就原样透传」提示词 + stripPreamble
      → 前端 isReport() 正则 + ReportCard 逐行解析
```

后果是：

1. **前端靠正则猜「这是不是报告」**：报告首行不是 5 个以上 `=`，整份格式立刻退化成普通段落，不报错、只是变丑。
2. **模型输出要迁就文本格式**：`normalize()` 删掉 `**`、反引号、代码围栏，因为前端是纯文本渲染。
3. **用户要等**：一次执行规划 + 3 个工具 + 作答，本地 1.5B 要 9~26 秒，期间只有一个三点动画。

## 决策

**回答 = 模型流式输出的 markdown；工具只负责查数据。**

1. 新增 `POST /api/runtime/stream`（SSE），执行放到独立线程池，过程中推送
   `start / plan / step / answer / done / error` 六类事件。
2. 工具数据结构化返回在 `plan.steps[].result` 里，**只喂给模型，不向前端回显**
   （`plan` 事件刻意不带 result）。
3. `GENERATE_REPORT` 保留且仍可被规划，但它的产物只是「素材之一」，形态由模型决定。
4. 前端引入 markdown 渲染（`markdown-it` + `DOMPurify`），后端不再删任何标记。

## 为什么这么选

| 备选 | 为什么不选 |
|---|---|
| 保留报告形态，只加流式 | 报告是一次性拼出来的字符串，没有「增量」可言；要流式就得先让它变成模型输出，绕不开 |
| 把工具结果直接流给前端 | 工具返回的是原始 JSON，展示价值低（用户要的是结论），而且会把「怎么实现」暴露成一屏字段 |
| 前端继续用正则识别报告 | 这正是本次要拆掉的耦合：格式一改就静默降级，且模型改写后识别率不可控 |
| 用 WebFlux / Reactor 做流式 | 为了两个接口引入整套响应式栈，与项目其余部分（阻塞 MyBatis、同步 Pipeline）风格冲突 |
| `EventSource` 直连 | SSE 规范里 EventSource 只支持 GET、不能带请求体，而这里必须 POST JSON |

### 几个具体取舍

- **`SseEmitter` + `fetch` + `ReadableStream`**：Spring MVC 原生支持，前端用 `getReader()` 读裸流。
  代价是前端要自己切帧（按空行、容忍 CRLF、忽略 `:` 注释行）。
- **进度监听器挂在 `AgentContext`**：不用 ThreadLocal（池化线程易泄漏）、不用 EventBus 按 traceId 路由
  （需订阅/反订阅，漏了就是内存泄漏）、不放 `RuntimeResult`（对外 VO 会被序列化）。
  默认 `NOOP`，同步接口与 122 个既有单测零影响。
- **客户端断开只停推送，不中止执行**：写 SSE 失败在 `SseStreamSink` 内部吞掉并标记关闭。
  若让它冒泡，`DefaultPipeline` 的 catch 会把 plan 标成 FAILED，落库内容变成「执行失败：…」。
- **半截回答保留**：已推给前端的增量撤不回，保留比清空更符合预期，用 `truncated` 标记；
  而**一条增量都没有**时不回退工具报告，置空并回报「回答生成失败」。
- **保留 `/execute`**：它是既有 API 契约与测试锚点，流式是新增能力而非替换。

## 代价与限制

1. **流式接口需要一个线程池**：core 4 / max 16 / queue 64，拒绝时回 `busy` 事件。
   单机演示够用，多实例部署时队列是进程内私有的，不是真正的背压。
2. **`done` 之前不落库**：`MemoryPersistNode` 仍在 Pipeline 内（`@Order(4)`），
   所以「前端看到完成 ⇒ 库里已有」，但也意味着**执行完才写库**，中断的那一轮只剩 user 消息 + 半截回答。
3. **小模型会写「粘连标题」**：`### 结论根据执行结果，内存 88%…` 把标题和正文写在同一行。
   渲染层做了一次保守降级（像标题才留标题），不改写文字。根治要靠更大的模型。
4. **`answer` 帧做了 40ms / 64 字符合批**：客户端看到的是「一小段一小段」而不是严格逐字，
   这是为了把几百个 TCP 小包压到 1/10；`done.data` 始终是完整文本，漏帧可兜底。
5. **不展示工具数据**：调试要去读 `done.plan.steps[].result` 或等 M2 Trace 落库。
6. **`max-tokens` 提到 2048**：回答从「固定 316 字报告」变成按需生成，1024 容易在末尾被截断。

## 被否的具体做法

- **不改 `LlmClient.chat` 签名、新增抽象方法**：会让 3 个测试 fake 全部编译失败；
  改为 `default streamChat(...)`，不支持的实现直接抛异常，降级决策留给调用方。
- **单独起 `OpenAiCompatibleStreamClient`**：会与 `LlmConfig` 的 baseUrl / Bearer / 超时形成两套真相；
  改为抽 `buildBody()` 复用，流式走 `RestClient.exchange` 读 `InputStream`——
  顺带用上了 `setReadTimeout` 的「读空闲」语义，正好适合 SSE。
- **用 `CallerRunsPolicy`**：会把长任务退回 Tomcat 线程执行，等于把「不占用请求线程」的收益抹掉。
- **给 `/execute` 加 `stream=true` 参数**：同一 URL 两条路径，契约与测试都会分叉。

## 验证

| 项 | 结果 |
|---|---|
| 单测 | **161 个用例全绿**（新增 40 个：解析器 17、客户端 4、进度/统计 6、作答流式 7、执行体 6、控制器 4；另有 2 个真实模型联调用例默认跳过） |
| 真实 SSE（curl -N） | `HTTP 200`、`Content-Type: text/event-stream`、`Cache-Control: no-cache, no-transform`、`X-Accel-Buffering: no`；事件序列 `start ×1 / plan ×1 / step ×6 / answer ×166 / done ×1` |
| 真机 Ollama `qwen2.5-coder:1.5b` | 首片 657ms，14 片增量，聚合结果与增量拼接完全一致，`finishReason=stop`（该端点不发 `[DONE]`） |
| 前端交互（无头 Chrome） | 首个增量 5.1s 到达，文本长度采样 `20 → 63 → 114 → 155 → 205 → 252 → 303 → 348` 递增；8.8s 完成；刷新后 2 条消息从服务端恢复 |
| 回答形态 | 同一问题：945 字（含模板原文）→ 435 字（结论 + 建议），数值仍准确引用 88% / 85% |

## 后续

- **M2 Trace**：把 `ExecutionHistory` 落库，前端才能「点 traceId 看过程」——
  现在 `plan`/`step` 事件只是过程播报，不留痕。
- **换更大模型**：1.5B 能通但格式不稳（粘连标题、偶尔复述规则），7B 以上体验会明显不同。
- **SSE 心跳**：长连接过网关时建议每 15s 发一次 `: ping`，当前未实现。
