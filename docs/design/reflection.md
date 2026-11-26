# Reflection 模块设计

> 最后校对：2026-11-26 · 与代码冲突时以代码为准

## 1. 解决什么问题

执行链原本是纯 Fail-Fast：任何一步抛异常，整条计划立刻失败。但失败分两类——
**瞬时错误**（超时、连接抖动、限流）和**确定性错误**（参数非法、权限不足、工具不存在）。
把第一类也直接判死，代价是用户要手动重发一遍。

Reflection 在两者之间插一次判断：**这一步值得再试一次吗？**

## 2. 决策空间只有三个

| 动作 | 含义 | 典型场景 |
|---|---|---|
| `RETRY` | 同一工具再跑一次 | 读超时、连接被拒、429 |
| `SWITCH_TOOL` | 换同能力域的另一个实现 | 工具本身不可用、实现有缺陷 |
| `ABORT` | 放弃，走原有 Fail-Fast | 输入非法、缺参数、权限不足 |

**刻意不做「重新规划」**：那会让一次失败变成一次新的规划调用，成本和不确定性都翻倍，
而且修改计划意味着 Planner 的产出被判错，属于另一个问题（计划质量），不该混在失败恢复里。

## 3. 接入点

`DefaultPipeline.executePlan` 的步骤 catch 块：

```
step 抛异常
   ↓
plan.status = REFLECTION          ← 状态可观察，不是含糊的 STEP_EXECUTING
   ↓
reflection.decide(失败现场)
   ↓
RETRY / SWITCH_TOOL 且预算 > 0 ──→ 记一条失败轨迹，retryCount+1，continue 重跑同一步
   ↓ 否则
ABORT ──→ 记一条失败轨迹 → Plan FAILED → 返回
```

`SWITCH_TOOL` 落地方式：把失败的工具 ID 放进 `excludedToolIds`，两阶段解析时过滤掉，
因此下一轮不可能再选回同一个实现。

## 4. 防循环的四道闸

反思是「失败处理」，一旦它自己出问题，很容易变成死循环的来源。所以：

1. **预算 1 次，按执行计**：`RETRY_BUDGET` 是 `executePlan` 的局部变量，整条计划共用一份，
   不是「每步各一次」；也不是全局状态，多请求并发互不影响。
2. **反思失败即放弃**：端口抛异常、输出为空、JSON 非法、动作不在枚举内，全部返回 `ABORT`。
3. **换工具无候选即放弃**：能力域下只有当前工具时，`SWITCH_TOOL` 降级为 `ABORT`，
   否则会反复选回同一个。
4. **建议的工具必须在候选内**：模型给出的 `suggestedTool` 不在候选列表时，退化为候选中的第一个。

## 5. 模型契约

只输出一个 JSON 对象，不给解释空间：

```json
{"action":"RETRY|SWITCH_TOOL|ABORT","reason":"不超过40字","suggestedTool":"仅 SWITCH_TOOL 时给出"}
```

提示词里带四块上下文：任务目标、失败步骤（action + 工具）、错误原文（截断 500 字）、
已完成步骤、可换用的工具。温度固定 0——同一错误在两次执行里得到相反结论，比判错更难排查。

解析容忍 markdown 围栏与前后废话：截取第一个 `{` 到最后一个 `}` 再解析。

## 6. 留痕

`ExecutionHistory.HistoryEntry` 增加 `reflection` 与 `retryCount` 两列，
落库后就是 `execution_step.reflection` / `execution_step.retry_count`（建表时已预留，未改表）。

**失败的那次尝试也要记一条**，否则轨迹里只看到成功的一次，事后会误以为「本来就没失败」。
一次「失败 → 重试成功」的执行，在轨迹里是两行：

```
step 0  success=0  retry_count=1  reflection="RETRY: 网络读取超时属瞬时错误，可重试"
step 1  success=1  retry_count=0
```

## 7. 验收记录（2026-11-26）

给 `QueryMetricTool` 临时注入一次 `SocketTimeoutException`，真实调用 glm-4.7：

- 模型结论：`RETRY: 网络读取超时属瞬时错误，可重试`
- 实际行为：同一步失败一次后重跑，第二次成功，整条执行 `finished`
- 轨迹：2 行，`step_count=2`，总耗时 21.4s（含一次反思调用 + 一次重试）

## 8. 已知限制

- 只做失败反思，**不做「结果是否充分」的成功路径评审**（明确排除在 M3 范围外）
- 不做多轮反思：重试后仍失败直接放弃
- 不修计划：不修改后续步骤，也不重排步骤
- 反思质量没有评估机制，`reason` 只作为事后人工判断的依据
