# ADR-006：LLM 规划必须带参数契约，并在解析阶段校验 inputMapping

- 状态：已采纳
- 日期：2026-11-12
- 关联：ADR-004（AgentContext 唯一通信通道）、ADR-005（Capability → Tool 两级解析、LLM 参与工具选择）
- **修订**：[ADR-010](010-llm-decides-tool-usage.md) 起，契约为 `ToolParameter` 结构化形式；契约校验失败不再是「回退规则计划」，而是带错误反馈重试一次后抛错

## 背景

引入 `LlmPlanner` 后，模型只拿到 `action` 和一句中文描述。它不知道每个 action 需要什么参数、
会输出什么字段，于是按字面理解去猜：

```json
{"action":"QUERY_METRIC","inputMapping":{"CPU使用率":"$.cpuUsage"},"outputKey":"cpuUsage"}
```

真实工具读的是 `serverId`，`CPU使用率` 这个键永远不会被读取。执行链路完全"成功"：

- `prepareInput` 把 `CPU使用率` 塞进 map，Tool 忽略它
- `QueryMetricTool` 退回默认 server-001
- `GenerateReportTool` 拿不到 `metrics` / `analysis`，全部输出 `unknown`

**这类静默错误比直接失败危害更大**：HTTP 200、计划全 SUCCESS、报告却是一份假数据。

## 决策

### 1. 能力描述携带参数与字段契约

`ActionDescriptor` 从 `(action, description)` 扩展为
`(action, description, inputParams, outputFields)`，由 `ToolActionCatalog` 从
`ToolMetadata.inputSchema / outputSchema` 汇总生成。

同一 action 有多个实现时（基础版 / 深度版）取**并集**：

- 输入并集安全：两档实现共享同一入参契约（ADR-005 的前提）
- 输出并集必要：深度版独有字段也要出现在提示词里，否则模型会以为"没这个字段"而猜测

Planner 仍不接触 Tool 实例，拿到的只是字符串（AP-016 边界不变）。

### 2. 解析阶段校验参数名，非法即拒绝

`PlanResponseParser` 校验 `inputMapping` 的键必须属于该 action 的输入参数，
否则抛异常，由 `LlmPlanner` 带错误反馈重试（重试策略见 ADR-010）。

**在解析层拒绝，而不是在运行时兜底**，理由：

- 运行时兜底只能发现"值为 null"，无法区分"可选参数没传"和"键名写错了"
- 带错键的计划只会产出假数据，不如直接失败、让模型按错误信息重来
- 错误信息里带上可用参数名，便于定位是提示词问题还是模型能力问题

未声明输入契约的 action 跳过名称校验，避免把"没有元数据"误判成"参数非法"。

### 3. inputMapping 支持字面量，但只限标量参数

联调时模型写出了 `"serverId":"server-001"`——语义完全正确，但旧实现按 JsonPath 解析得到
null，用户指定的服务器被静默丢弃（这也是"用户无法指定服务器"的根因）。

因此约定 `inputMapping` 的取值有两种：

| 写法 | 含义 | 适用 |
|---|---|---|
| `"$.serverMetrics"` | 从前序步骤结果取值 | 任意参数，结构型必须用这种 |
| `"server-001"` | 字面量，原样传给 Tool | 仅 String / 数字等标量参数 |

结构型参数（`Object` / `List`）写字面量一定拿不到对象，解析阶段直接拒绝。

## 被否掉的方案

| 方案 | 否决理由 |
|---|---|
| 计划里直接写 `toolId` | 计划绑定具体实现，违背 ADR-003 的两级模型；换实现要改计划 |
| 不做校验，让运行时产生 null | 静默错误，演示时表现为"报告全是 unknown"，排查成本最高 |
| 校验失败时重试一次 LLM | 成本翻倍，且小模型往往重复同样的错误（当时还有规则 Planner 可回退；该兜底后来也随 ADR-010 删除） |
| 在 Tool 内部做参数容错（猜键名） | 把契约问题推给每个 Tool，新增工具都要重复实现 |

## 后果

**收益**

- 模型能产出合法 `inputMapping`，端到端报告不再出现 `unknown`
- 模型能力不足时，失败是显式的（契约重试后抛错），不会伪装成成功
- 用户可以通过字面量指定目标服务器，修复了"只能查 server-001"的缺口

**代价与限制**

1. 标量判定依赖参数说明的首个类型词（如 `"String，服务器ID"`），是临时约定。
   后续应把 `inputSchema` 改为结构化（type / required / description）。
2. 只校验键名与取值形态，**不校验必填**：漏传 `metrics` 仍会通过，
   表现为分析结果 NORMAL 而非报错。
3. 并集契约意味着：模型可能映射到深度版独有字段，而运行时选中了基础版 → 值为 null。
   当前两档输出是超集关系，暂不构成问题。

## 验证

- 单元测试：非法参数名、结构型参数写字面量、无契约时不误伤、并集契约
- 端到端（本地 Ollama `qwen2.5-coder:1.5b`）：

```text
QUERY_METRIC    inputMapping={serverId=server-003}
ANALYZE_METRIC  inputMapping={metrics=$.serverMetrics}
GENERATE_REPORT inputMapping={analysis=$.analysisResult, metrics=$.serverMetrics}

报告：服务器 server-003 / CPU 71% / 内存 88% / 磁盘 76% / 健康状态 WARNING
```
