# Tool 模块设计

> 最后校对：2026-11-27 · 与代码冲突时以代码为准

## 1. 职责与边界

Tool 模块回答一个问题：**Planner 说"要查指标"，Runtime 怎么找到一个能查指标的 Java 对象并调用它。**

它负责：
- 能力（Capability）与工具（Tool）的注册、匹配、定位
- 向决策层暴露 Metadata（描述、参数契约、选择理由的记录点）

它不负责：
- 判断"要不要工具"（Planner 决定，见 `design/planner.md`）
- 决定"选哪个工具"（ToolSelector 决定，本模块只给候选）
- 执行编排（Pipeline 决定，见 `design/pipeline.md`）

## 2. 两级模型

```
Capability（能力域）        Tool（具体实现）                       Action
metric-analysis        ├─ QueryMetricTool              QUERY_METRIC
                       ├─ QueryMetricDeepTool          QUERY_METRIC_DEEP
                       ├─ QueryMetricTrendTool         QUERY_METRIC_TREND
                       ├─ AnalyzeMetricTool            ANALYZE_METRIC
                       └─ GenerateReportTool           GENERATE_REPORT

service-topology       ├─ ListServersTool              LIST_SERVERS
                       ├─ ListServicesTool             LIST_SERVICES
                       └─ QueryServiceStatusTool       QUERY_SERVICE_STATUS

observability          ├─ QueryLogsTool                QUERY_LOGS
                       ├─ ListAlertsTool               LIST_ALERTS
                       └─ TraceRequestTool             TRACE_REQUEST

ops-diagnosis          ├─ CorrelateEvidenceTool        CORRELATE_EVIDENCE
                       └─ PlanRemediationTool          PLAN_REMEDIATION
```

- `Capability` 是**管理单位**，一个能力域下有 1..N 个可互换或互补的实现
- `Action` 是**能力抽象**，Planner 只输出 action 标识，永远看不到 `Tool` 类
- `Tool` 是**执行单位**，`execute(Map<String,Object>)` 拿到的是扁平的参数 Map

为什么要分两级：新增一个"更快的查询实现"不需要改计划格式，也不需要让模型重新学习；
模型视角只有 action，实现替换对它是透明的。

**能力域按「视角」划分，不是按技术栈**：metric 是机器视角、topology 是服务视角、
observability 是请求视角、diagnosis 是收口判断。这样每个 action 的候选集天然收敛到 1 个，
选择器走 single 短路——把"该查日志还是查指标"留给 Planner，而不是让选择器拿一句话去猜。

### 演示数据的一致性约束

`OpsFixtures` 与 `MetricFixtures` 共用同一套机器编号与数值，四个数据源指向**同一个故障剧本**
（order-service 变慢 → 依赖的 mysql-primary 缺索引全表扫描 → 内存/buffer pool 被推高）。

这是多步诊断能成立的前提：只要有一处数值自相矛盾，`CORRELATE_EVIDENCE` 就会把矛盾当成新证据，
输出看起来合理但完全错误的根因。数据里还刻意留了一条干扰项（server-001 CPU 95% 来自导出批处理），
用来检验工具链是在"定位"还是在"附和"。


## 3. 执行期两阶段解析

`DefaultPipeline#resolveToolForStep` 把一次 action 解析成 Tool 实例：

```
action
  │
  ├─ 1. registry.matchCapabilities(action)      → List<CapabilityMetadata>
  ├─ 2. selector.selectCapability(...)          → capabilityId
  ├─ 3. registry.getToolMetadata(capId, action) → List<ToolMetadata>
  ├─ 4. selector.selectTool(...)                → ToolSelection(toolId, reason, source)
  └─ 5. registry.resolveTool(capId, toolId)     → Tool 实例
```

约束：**决策层全程只接触 Metadata，不接触 Tool 实例**（ADR-005）。这样把"选择"换成模型时，
模型看到的是描述与参数，而不是 Java 对象，也让选择理由可以完整落进执行轨迹。

解析失败（无候选、选择为空、定位不到）统一返回 `null`，由 Pipeline 抛错并进入 fail-fast。

## 4. 两个选择器

| 实现 | 角色 | 行为 |
|---|---|---|
| `LlmToolSelector` | `@Primary`，默认 | 候选只有 1 个时直接短路，不调用模型；否则把候选描述交给 LLM 选，失败回退规则选择器 |
| `RuleToolSelector` | 兜底 | 按 action 匹配第一个候选能力 / 工具，确定性、零成本 |

短路很关键：绝大多数步骤在注册表里只有一个实现，为它付一次模型调用纯属浪费。

## 5. 注册与扩展

注册入口只有一个：`ToolRegistryConfig#registerDefaultCapabilities`（`@PostConstruct`）。

新增一个工具的最小步骤：
1. 实现 `Tool`，在 `ToolMetadata` 里写清 action、参数契约（`ToolParameter`）与适用场景
2. 在 `ToolRegistryConfig` 里 `capability.addTool(new XxxTool())`

不需要改 Pipeline、不需要改 Planner。**参数的描述文本会直接进规划提示词**，
所以它是契约的一部分，不是注释——写得含糊，模型就会臆造参数名。

## 6. 已知限制

- 十三个工具都是 demo 级：`MetricFixtures` / `OpsFixtures` 里硬编码 4 台机器与 1 个故障剧本，
  没有真实采集、没有接入监控系统
- **排查依赖单次规划**：计划是一次性生成的，读不到上一步的返回值，
  因此不存在"先看清单再决定查哪台"的自适应排查；工具因此接受服务名与 serverId 两种标识，
  以降低对静态映射的依赖
- `CORRELATE_EVIDENCE` 的根因判定是规则式（关键词 + 字段特征 + 加权），不是学习出来的模型；
  证据类型不符会被拒收（见 `ignoredInputs`），但仍无法判断证据本身是否可信
- `PLAN_REMEDIATION` 只产出待审批的 dry-run 方案，不执行任何变更
- 注册是编译期写死的，没有自动发现、没有 MCP 接入（PRD 明确不做）
- 工具无独立超时控制，依赖 LLM / HTTP 层超时

## 7. 相关决策

- [ADR-005](../adr/005-llm-tool-selection.md)：LLM 参与工具选择，候选以 Metadata 形式提供
- [ADR-010](../adr/010-llm-decides-tool-usage.md)：工具能力对模型完全可见，判定权归模型；
  深度查询因此拆成独立 action，避免目录折叠导致模型看不到差异
- [ADR-006](../adr/006-plan-contract-validation.md)：参数契约在解析阶段校验
