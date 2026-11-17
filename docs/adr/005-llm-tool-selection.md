# ADR-005: LLM 参与工具选择（L3）

- **状态**：已采纳
- **日期**：2026-11-09
- **相关**：ADR-003（Planner 与 ExecutionPlan 分离）、ADR-004（AgentContext 作为唯一通信通道）
- **修订**：工具可见性与选型空间的结论已被 [ADR-010](010-llm-decides-tool-usage.md) 部分修订 —— 深度版已拆为独立 action，`query-metric` 与 `query-metric-deep` 不再共存于 `QUERY_METRIC`，选择器在真实工具集上恒走 single 短路（两级解析机制本身保留）
- **影响模块**：`tool`、`llm`、`runtime/pipeline`、`agent/domain/ExecutionHistory`

## 背景

平台已有两层决策：

- **L1 — action 选择**：`LlmPlanner` 把用户意图转成 `ExecutionPlan`，每步给出 `action`
- **L3 — Tool 选择**：`ToolSelector` 在同一 `action` 的候选 Tool 中做选择

在此之前，`metric-analysis` 能力域下每个 action 只有一个 Tool 实现，`RuleToolSelector` 的「取第一个候选」等同于「唯一候选」，**LLM 选择没有决策空间**。

为了验证「决策层可以 LLM 化」这一架构假设，需要先造出真实选择空间，再让模型参与选择。

## 决策

### 1. 只做 L3，不动 L1 / L2

- L1 已由 `LlmPlanner` 承担
- L2（Capability 选择）当前只有一个能力域，做 LLM 化没有收益，继续走规则
- 因此 `LlmToolSelector.selectCapability` 直接委托规则选择器

### 2. 引入 `ToolSelection` 作为选择结果

```java
public record ToolSelection(String toolId, String reason, String source) {}
```

`source` 取值：`single` / `rule` / `llm` / `fallback`。

理由：只返回 `toolId` 会丢失「为什么选它」，无法审计、无法在 UI 展示、无法作为 Reflection 的输入。选择理由属于执行轨迹，写入 `ExecutionHistory`。

### 3. 候选唯一时短路

`selectTool` 在 `candidates.size() == 1` 时直接返回 `ToolSelection.single(...)`，**不调用模型**。

理由：避免每步白烧一次模型调用；当前 3 步计划中有 2 步只有单一实现。

### 4. 输出必须可校验，失败回退规则

- 模型输出 `{"toolId":"...","reason":"...","confidence":0.0}`
- `toolId` 必须落在候选集合内，否则抛异常
- 超时 / 非 JSON / 候选外 / 未启用 → 回退 `RuleToolSelector`，`source` 标记为 `fallback`
- 回退默认值由注册顺序决定：基础版在前，因此默认 `query-metric`

### 5. 开关与配置

- `app.llm.enabled`：总开关
- `app.llm.tool-selection-enabled`：仅关闭工具选择，保留 LLM Planner
- 两者都关闭时，行为与 V1.1 完全一致

### 6. 选择空间由产品定义，不由选择器伪造

注册两个 `QUERY_METRIC` 实现：

| Tool | 覆盖范围 | 定位 |
|---|---|---|
| `query-metric` | CPU / 内存 / 磁盘 | 日常巡检，成本低 |
| `query-metric-deep` | 再加负载 / 网络 / 进程数 / 采样 | 全面体检 |

两档输入契约一致（`serverId` 可选），下游 `AnalyzeMetricTool` 对缺失字段按 0 处理，因此 Planner 与下游都无需感知选中了哪个。

## 后果

**正面**

- 决策层真正可替换：`RuleToolSelector` 与 `LlmToolSelector` 同一接口
- 选择过程可审计：来源 + 理由进入 `ExecutionHistory`
- 成本可控：单候选短路，只有存在真实选择时才调用模型
- 失败不影响可用性：任何异常都回退规则

**负面 / 代价**

- `ToolSelector.selectTool` 返回值变更，属于破坏性接口调整（已完成全部调用点与测试迁移）
- 每次真实选择增加一次模型调用（实测 deepseek 2.5s / qwen 7.4s）
- 提示词质量直接影响选择准确率，需要持续调优

## 备选方案

| 方案 | 拒绝理由 |
|---|---|
| 一次调用同时选 Capability + Tool | 当前只有 1 个能力域，收益为 0；接口复杂度提前引入 |
| 由 Planner 在计划里直接给 `toolId` | 违背 ADR-005（Plan 不绑定 Tool），两级能力模型退化 |
| 只记录 `toolName`，不记录理由 | 无法回答「为什么选它」，探索与排障价值不足 |
| 每步都调用模型（即使单候选） | 成本与延迟无收益增加 |

## 验证

- 单测：单候选短路、正常选择、非法 toolId、非 JSON、开关关闭（`LlmToolSelectorTest`）
- 解析器单测：合法 / markdown 包裹 / 候选外 / 非 JSON（`ToolSelectionParserTest`）
- 选择空间单测：同一 action 两个候选、深度版输出包含基础版字段（`MetricToolSelectionSpaceTest`）
- 真实联调：`deepseek-flash` 在「全面检查、重点看网络和负载」场景下选中 `query-metric-deep`，来源 `llm`
