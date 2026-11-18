# ADR-011：项目清理的四项不可逆决定

- 状态：已采纳
- 日期：2026-11-18
- 关联：[ADR-002](002-pipeline-execution-model.md)（执行模型）、[ADR-005](005-llm-tool-selection.md)（工具选择）、[PRD](../PRD.md)
- 影响范围：文档体系、event 模块、trace 模块、若干被删除的类与依赖

## 背景

项目经历了四个月、55 个提交的演进，功能是通的（V1.1 + V2/M1），但仓库本身开始互相打脸：

1. **两套 ADR 并存**：`docs/adr/` 全局 11 篇，`docs/02-modules/*/*-adr.md` 模块级 51 条，
   各自从 `ADR-001` 起编。同一个 `ADR-009` 在仓库里指三件事（空计划直接作答 / 节点与计划模式收敛 /
   Registry 职责边界），代码注释引用它时无法判断指哪一个。
2. **设计文档大面积过时**：`tool-registry.md` 915 行，完全不知道 `QUERY_METRIC_DEEP` 存在；
   `memory.md` 写着"待开始"，而 M1 已完整落地；三份架构总览版本号互相矛盾。
3. **死代码与死依赖**：整套 `system` 用户栈（6 个类）无调用方；`AgentExecutor` 因 `PlannerNode`
   必定产出计划而永不可达；`PlanType` 零引用；`WebConfig` 空实现；redis starter 与 hutool-all
   零使用。
4. **配置硬伤**：`application-prod.yml` 没有 `app.llm`，而规则 Planner 已被 ADR-010 删除，
   意味着生产环境不带环境变量启动后每次执行必然失败。

## 决策

### 1. 模块级 ADR 体系退役，不再重新编号

不采用"给模块 ADR 换前缀（PIPE-001 / TOOL-001）"的方案，因为那需要重编 51 条记录并同步
全部代码注释，收益只是保住一个编号形式；而模块内的设计理由本来就依附于模块设计文档。

- 8 篇 `*-adr.md` 整体归档到 `docs/archive/module-adr/`，文首声明退役
- 仍准确的设计内容并入 `docs/design/<module>.md`
- 代码注释引用模块内决策时，写文档路径而不是编号：`见 docs/design/pipeline.md`

全局 ADR 保留 `ADR-001 ~ 011`，编号全仓唯一，代码可直接引用。

### 2. 文档分四层，README 是唯一入口

| 层 | 目录 | 回答什么 |
|---|---|---|
| 里程碑 | `docs/PRD.md` | 做到什么算完成 |
| 约束 | `docs/principles.md` | 长期不能破的 38 条原则 |
| 决策 | `docs/adr/` | 为什么选这条路，否掉了什么 |
| 设计 | `docs/design/` | 模块怎么实现、边界在哪 |

`docs/archive/` 只放历史快照，明确声明不维护。根目录三份一次性报告全部移出。

### 3. EventBus 保留，但必须接上消费者

`event` 模块此前只有 `publish`、没有 `subscribe`，事件是纯空转。两个选项：

- 删除：更干净，但要推翻 AP-004（EventBus 负责事件传播）与 AP-012（Context 共享数据 / Event 通知状态）
- 保留并接入真实消费者

选后者：Trace 落库需要一个与主流程解耦的旁路观察者，`TraceEventListener` 订阅
`ExecutionPlanCompletedEvent` 记录执行摘要，这是 EventBus 的第一个真实用途。
**若 M2 结束时仍无消费者，则删除 EventBus 并另行记录 ADR**，不留空转的基础设施。

### 4. Trace 用双表 + 节点落库，不用单个 JSON 列

```
execution_trace   一行 = 一次执行（traceId, conversationId, plan, status, 耗时, token）
execution_step    一行 = 一个步骤（step_index, action, tool, selection_reason, 入参/出参 JSON, 反思结论）
```

否掉"整条轨迹存一个 JSON 列"：查询要按步骤排序过滤，Reflection 要按步骤回写结论，
JSON 会让这些操作退化成应用层解析；也否掉"每个事件一行"的纯事件溯源，学习项目不需要那个复杂度。

落库点：`DefaultAgentRuntime` 收口（在 `backfillLlmStats` 之后）。原本计划用 `@Order(5)` 的
`TracePersistNode`，实现时否掉了：`modelName` / `tokenUsage` 是 Pipeline 跑完后才由 Runtime
回填的，节点落库会永远写入 null 统计。Runtime 收口同时覆盖「规划阶段就抛异常」的早退路径
（写一条 `step_count = 0` 的轨迹），并且 `TraceService` 以 traceId 幂等，正常路径与兜底可以都调用。

## 后果

**收益**

- 代码里不再出现无法解析的编号，`grep ADR-` 的结果全部可点开
- 仓库净减约 440 行死代码，依赖减少两个（redis、hutool）
- 生产配置缺失从"运行期每次 500"提前到"启动期拒绝启动"
- EventBus 与 ExecutionHistory 从"预留"变成有真实消费者的组件

**代价与限制**

- 归档的 51 条模块 ADR 不再有编号，历史提交里的 `ADR-009` 无法自动映射，只能靠归档目录检索
- `docs/design/` 只保留 6 篇仍准确的设计 + 新增 tool/trace/reflection，其余模块暂时没有设计文档
- Trace 双表带来了 schema 变更，`schema.sql` 需要手工重跑一次
