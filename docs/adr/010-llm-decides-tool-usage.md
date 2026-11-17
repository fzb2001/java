# ADR-010：工具能力对模型完全可见，判定权归模型

- 状态：已采纳
- 日期：2026-11-17
- 相关：ADR-005（两级工具解析）、ADR-006（计划契约校验）、ADR-009（空计划直接作答）、ADR-008（流式回答）

## 背景

用户提出：

> 我要做的是一个可以自由判断是否需要使用工具的 Agent 系统，Planner 应该由 LLM 判断来制定，应该是把用户输入和工具一起都丢给 LLM 才应该可以做到这样吧。

先纠正一个误解：**「把用户输入和工具一起丢给 LLM」已经做到了**。`LlmPlanner` 把 action 契约渲染进 system prompt，把 userInput + 历史 + Agent 描述放进 user message，一次调用让模型决定空计划还是 1-8 步；全仓没有 `looksLikeToolQuery` 之类的代码侧判定。ADR-009 的「你好 → 空计划」就是模型自己判的。

但用户的直觉仍然指向了真实问题。审查后发现四处缺口：

| # | 缺口 | 证据 |
|---|---|---|
| 1 | 判断依据是**关键词清单**（「什么是」「你好」「谢谢」枚举），本质是人类写的 if-else | ADR-009 为稳定 1.5B 埋的补丁 |
| 2 | **工具被折叠**：`query-metric` 与 `query-metric-deep` 同为 `QUERY_METRIC`，`ToolActionCatalog` 只保留基础版 description，深度版的 name / 描述 / toolId 全部消失 | `listActions()` 的 `computeIfAbsent` |
| 3 | 参数契约是 `Map<String,String>` 一句中文，不是 Schema | `ActionDescriptor.inputParams` |
| 4 | 规划一次性，执行中零 LLM 决策 | `DefaultPipeline.executePlan` |

其中第 2 条最致命：**模型不知道「有个能查负载和网络的版本」**，于是「要不要查负载」这个本该由规划解决的问题，被降级成 `LlmToolSelector` 拿 24 个字去猜。

另有一条隐藏问题：`RuntimeData.getByPath` 直接按 key 查 Map、不支持 `$.a.b` 下钻，所以渲染进提示词的那 12 个输出字段说明**对编排零价值**——模型看到了也用不上，只撑长提示词。

## 决策

### 1. 工具能力对模型完全可见：拆 action，而不是给 PlanStep 加 toolId

`QueryMetricDeepTool.getAction()` 改为 `QUERY_METRIC_DEEP`（生产改动 1 行）。

备选方案是「`ActionDescriptor` 带 variants + `PlanStep.toolId`」，被否，原因有两个：

- **会让 `LlmToolSelector` 变成死代码**。Planner 一旦指定 toolId，选择器就必须不调用（否则同一决策做两遍、可能互相推翻），而当前工具集 100% 的步骤都会被指定 —— 那一层永远不执行。
- **引入两个真相来源**。计划里的 toolId 与选择器的输出必须始终一致，这属于自找的同步负担。

拆 action 之后，每个 action 候选唯一，选择器走 `single` 短路，**反而少一次模型调用**（原来每次查询都要二选一）。同时 `ToolActionCatalog` 的字段并集谎言自动消失：基础版不再宣称能返回 `load1` / `networkIn`。

### 2. 产出信息从提示词退场，只留字段名

`ActionDescriptor.outputFields`（字段名 → 说明）改为 `provides`（纯字段名列表）。

理由来自代码事实，不是审美：`inputMapping` 的 `$.xxx` 指向**步骤级 outputKey**，不是工具字段名；子字段下钻不被支持；下游 `ANALYZE_METRIC` / `GENERATE_REPORT` 接收整个对象而非按字段取。字段说明对编排的作用是 0。`ToolMetadata.outputSchema` 保持不动（未来 schema-aware 作答还要用）。

### 3. 参数契约结构化，但归一化只发生在适配器

新增 `ToolParameter`（type / required / description / allowedValues / example），`ToolMetadata` 的字段类型不动。

`ToolActionCatalog` 是六边形边界上的防腐层，转换只在那里发生 —— 四个 Tool 实现、`LlmToolSelector`、`ToolSelectionParser` 一行未改。老写法（一句中文）与新写法（结构化 Map）由 `ToolParameter.parse` 同时支持，可渐进迁移。

顺带删掉 `PlanResponseParser` 里按字符串前缀猜类型的 `SCALAR_TYPE_PREFIXES`，改用 `param.scalar()`。

### 4. 提示词去清单化：判断依据是「数据从哪来」，不是「句子里有没有某个词」

判断段改为三次自检：

1. **数据来源**：答案里的数字/状态是从系统读的，还是常识就成立？
2. **目标是否具体**：指的是不是某台具体机器？
3. **反事实**：不许我调工具，我还能不能给出不自相矛盾的回答？

加一条反关键词元规则（「不要因为出现 CPU 就查，也不要因为出现『为什么』就不查」），只放两组最小对比对（「什么是 CPU 负载」vs「server-001 的负载是多少」）——**不放六组**，否则又变成新清单。

保留「不确定时用工具」这条安全默认：漏查会让作答节点在没有任何数据时硬编，而执行链没有「发现缺数据再补一步」的机制；多查一次只是慢几秒。

步数改由交付物决定（只要数据 1 步 / 要原因 2 步 / 要报告 3 步），不再暗示「走完整条三步链路」。

### 5. 删除规则 Planner，失败改为契约重试

`DefaultPlanner` 写死三步、零分支。它作为兜底时会把「理解用户意图」静默降级成「永远走同一条流水线」，对「你好」也去查指标，而调用方看到 `success=true`。**这种假成功比明确失败更难排查**。

新的失败策略：

```
模型输出不符合契约 → 带错误反馈重试 1 次 → 仍失败抛 LlmException
传输层错误（超时 / 401 / 5xx）→ 不重试，直接抛
未配置端点 → LlmUnavailableException
```

重试提示拼进 **user 文本**，不回放 assistant 消息 —— 历史教训是小模型看到 assistant 回合会模仿其散文风格，进而破坏「只输出 JSON」的契约。

`allow-fallback` 配置删除，替换为 `plan-max-attempts`（默认 2）。保留一个永远不生效的开关只会让后来者以为还有安全网。

不做启动期 fail-fast：`app.llm.enabled` 默认 false，强制启动失败会挡住只想调前端的场景；且全仓没有 `@SpringBootTest`，这种检查在 CI 里根本触发不到。

## 实测

**判定矩阵**（glm-4.7，11 句 × 3 次，规划温度 0）：

```
exact 11/11, directionSafe 11/11, consistency 11/11
```

关键两项：

| 输入 | 结果 | 说明 |
|---|---|---|
| 查一下 server-002 现在的负载 | 1 步 `QUERY_METRIC_DEEP` | 模型自己认出「负载」需要全量版 |
| 看看 server-003 的内存 | 1 步 `QUERY_METRIC` | 认出基础版够用 |

**同一模型能区分两档并主动选择**，这是折叠时代拿不到的结果 —— 那时深度版对模型不存在，两个问题都会走同一个 action。

**无模型时的行为**（dev profile 指向本机 Ollama，服务未启动）：

```
POST /api/runtime/execute → code=-1, success=false, plan.steps=0
「端点不可达（http://localhost:11434/v1）… 请确认模型服务已启动」
```

即：明确失败，而不是偷偷产出三步计划。

## 过程中修掉的两个真实缺陷

**1. 请求体缺 charset 导致中文提示词乱码送达**

`contentType(MediaType.APPLICATION_JSON)` 不带 charset，智谱网关按 ISO-8859-1 解析请求体，约 3KB 的中文提示词成了乱码，模型返回的 JSON 里字段名被破坏成 `"action!!":"!":"!"`。

这个问题对所有「中文提示词 + 中文网关」的组合都存在，只是之前用 Ollama 没暴露。改为显式 `application/json; charset=UTF-8`。

**2. 推理模型的思考会吃光 token 预算**

glm-4.7 开启思考时，64 token 全被 `reasoning_content` 吃光、`content` 为空、`finish_reason=length`。客户端只读 `content`，于是整轮规划被判成失败。

新增 `thinking-enabled` 配置（默认 true 时**不发送任何字段**，对不支持的端点零影响；关闭时发 `thinking.type=disabled`）。规划是分类判断，不需要长链推理，关闭后单次调用约 5 秒。

同时让解析失败时回显原始响应（截断 300 字）与 `finish_reason`、`reasoning_content` 长度 —— 否则这类故障完全不可观测。

## 代价与仍未解决的问题

**代价：可用性下降是真实的。** 以前模型坏了还能出三步报告；现在模型坏了就是错误。这是明确的取舍，运维上要补端点健康检查。

**仍然存在（不粉饰）：**

1. **没有观察-再规划闭环**。计划在拿到任何数据前就固定，第 1 步查出 CRITICAL 也不能决定补查磁盘/网络。这是本次改造的本质上限。
2. **无法发现「查得不够」**。用户问网络问题、模型选了基础版，分析看不到 `networkIn` 会报 NORMAL。修它就得加「提到网络必须用全量版」的规则，又回到关键词匹配。
3. **类型不被强制**。`inputMapping` 只校验键名与「字面量 vs `$`」，不校验类型与必填。
4. **判断质量绑定模型**。这套提示词是针对某一类模型调过的，换端点必须重跑矩阵（`LlmJudgmentMatrixTest`）。
5. **空计划作答没有事实约束**。一条工具数据都没有，全靠提示词禁止编造，编了没下游能发现。
6. **只有一个能力域**。一旦接入日志、告警、配置变更，action 清单会从 4 条涨到 10+ 条，提示词会重新变成「长清单」——那时需要的是先选能力域，而不是更好的措辞。

## 被否方案

| 方案 | 否决理由 |
|---|---|
| `ActionDescriptor` 带 variants + `PlanStep.toolId` | 让 `LlmToolSelector` 变死代码；两个真相来源；违背 ADR-005 |
| 只改 description、action 不动 | 模型无法指定档位，执行仍由选择器猜；并集谎言照旧 |
| 独立意图分类器（两段式） | 多一次 LLM 往返；Planner 本来就能同时做这件事 |
| 保留 DefaultPlanner 作为兜底 | 假成功；且「模型判断失误 → 悄悄变成死板三步」是不可观测的能力悬崖 |
| 解析失败时返回空计划兜底 | 最危险：把「模型坏了」伪装成「无需工具」，正好绕开 ADR-009 用 `null`/`[]` 建立的区分 |
| 引入原生 function calling | 本次不做（L2 再上）。1.5B 不支持，且当前工具集只有 4 个扁平 action，收益不抵改造量 |

## 下一步最小切入点

- **L2 的第一步不是上模型，而是补信息**：`ToolActionCatalog` 把 `capabilityId` 写进 descriptor，`resolveToolForStep` 在单候选时跳过 `selectCapability`。等第二个能力域注册进来，L2 才真正拥有 ≥2 候选。
- **L3 的切入点是 `LlmRequest` 加 `tools`**：`ToolParameter → JSON Schema` 可直接映射（这是本次结构化契约的长期回报），保留文本 JSON 协议作为不支持原生 FC 的端点的降级路径。
