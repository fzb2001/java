# Tool / ToolRegistry（工具层）

> Module: Agent Runtime Core
>
> Version: 1.0
>
> Status: Design Stable
>
> Role: Capability Provider（能力提供层）

---

# 一、模块定位（Position）

Tool 提供实际执行能力（Database、HTTP、SNMP、MQTT、File 等）。

ToolRegistry 负责管理和查找 Tool：Pipeline 通过 action（能力标识）从 ToolRegistry 查找对应的 Tool 实现。

关系：

```
PlanStep
↓
Action（能力标识，如 "QUERY_METRIC"）
↓
ToolRegistry.getTool(action)
↓
Tool.execute(input)
```

---

# 二、为什么需要 ToolRegistry（Why）

没有注册中心时，Pipeline 需要直接知道每个 Tool 的实例，新增 Tool 需要修改执行代码。

引入 ToolRegistry 后：

- Pipeline 只依赖 action 字符串，不依赖具体 Tool 实现（AP-016 / AP-033）。
- 新增 Tool 只需注册，无需修改 Runtime / Pipeline（AP-022）。
- Tool 可替换、可动态选择。

---

# 三、Tool 接口（Interface）

接口定义（与代码一致，`tool/Tool.java`）：

```java
public interface Tool {

    // 工具标识，如 "QUERY_METRIC"、"SEND_EMAIL"
    String getAction();

    // 工具描述，供 Planner 选择工具时参考
    String getDescription();

    // 执行工具，输入为参数名 -> 参数值
    Object execute(Map<String, Object> input);
}
```

---

# 四、ToolRegistry 接口（Interface）

接口定义（与代码一致，`tool/ToolRegistry.java`）：

```java
public interface ToolRegistry {

    // 根据 action 获取 Tool，不存在返回 null
    Tool getTool(String action);

    // 注册 Tool
    void registerTool(Tool tool);

    // 判断是否存在指定 action 的 Tool
    boolean hasTool(String action);
}
```

---

# 五、默认实现（DefaultToolRegistry）

实现要点（`tool/DefaultToolRegistry.java`）：

- 通过 Spring `@Autowired List<Tool>` 自动收集所有实现 Tool 接口的 Bean。
- 注册时以 `action.toUpperCase()` 为键（大小写不敏感查找）。
- 新增 Tool 只需添加 `@Component` 注解，无需修改注册中心代码（AP-022）。

---

# 六、Action 与 Tool 的分离（Action vs Tool）

| 概念 | 语义 | 例子 |
|-|-|-|
| Action | 业务能力抽象（需要完成什么） | `QUERY_METRIC`、`SEND_EMAIL` |
| Tool | 技术实现（怎么完成） | `SnmpMetricTool`、`EmailTool` |

同一个 Action 可以由多个 Tool 实现（动态选择、替换）。

---

# 七、与各模块的关系

| 模块 | 关系 |
|-|-|
| Pipeline | 通过 `toolRegistry.getTool(step.getAction())` 查找并执行 Tool |
| Planner | 不直接依赖 Tool（AP-009 / AP-021） |
| AgentContext | Tool 结果按 outputKey 写入 RuntimeData，并记录 ExecutionHistory |

---

# 八、未来演进

## Version 1

- 内存 Map 注册中心
- action 精确匹配

## Version 2

- Tool 描述 / 输入 Schema（供 Planner 选择）
- Tool 分组、权限控制
- 远程 Tool（MCP）

---

# 九、总结

Tool 层核心原则：

1. Tool 提供具体能力，Action 负责能力抽象（AP-033）。
2. Pipeline 通过 action 查找 Tool，不直接绑定实现（AP-016）。
3. 能力必须可扩展，新增 Tool 不修改 Runtime（AP-022）。
4. Tool 调用必须经过管理层（AP-021）。

一句话：

> PlanStep 说"我要查询指标"（Action），ToolRegistry 说"这里有工具"（Tool），Pipeline 负责搭桥。

---

# 相关架构原则

- AP-015: Tool 负责提供具体能力
- AP-016: ExecutionPlan 不绑定 Tool
- AP-021: Tool 调用必须经过管理层
- AP-022: 能力必须可扩展
- AP-033: Action 与 Tool 分离
