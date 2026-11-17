package com.example.miniaagent.tool.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * 工具元数据（Tool Metadata）
 * <p>
 * 描述一个具体 Tool"怎么做"，供决策层（V1 规则 / 未来 LLM）在选定 Capability 后选择具体 Tool。
 * <p>
 * 决策层只接收 Metadata，不接收 Tool Java 实例（ADR-005）。
 * <p>
 * 符合 AP-015: Tool 负责提供具体能力
 * 符合 AP-033: Action 与 Tool 分离
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ToolMetadata {

    /**
     * Tool 唯一标识，如 "query-metric" / "snmp-query"
     */
    private String toolId;

    /**
     * 工具名称，如 "SNMP Device Query"
     */
    private String name;

    /**
     * 工具类型，如 "METRIC_QUERY"
     */
    private String type;

    /**
     * 工具作用描述，供决策层判断适合什么场景
     */
    private String description;

    /**
     * 何时该用本工具（语义条件，不是关键词）
     * <p>
     * 与 {@link #description} 分开写，是因为规划提示词需要「并列结构」而非长句：
     * 小模型对「何时用 / 何时不用」两行的注意力明显高于一段散文。
     * 这也属于工具的产品定义，归注册方维护，不归 Planner。
     */
    private String whenToUse;

    /**
     * 何时不该用本工具
     * <p>
     * 主要用来区分同类工具（如基础版 vs 全量版），说明边界而不是重复描述。
     */
    private String whenNotToUse;

    /**
     * 输入结构，描述调用 Tool 所需的参数（参数名 → 参数说明/类型）
     * <p>
     * 值可以是老写法的一句话（"String，服务器ID"），也可以是结构化 Map
     * （type/required/description/example），由 ToolParameter 统一归一化。
     */
    private Map<String, Object> inputSchema;

    /**
     * 输出结构，描述 Tool 执行后返回的数据（字段名 → 字段说明/类型）
     */
    private Map<String, Object> outputSchema;

    /**
     * 执行权限，如 "DEVICE_READ" / "DEVICE_CONTROL" / "DATABASE_READ"
     */
    private String permission;
}
