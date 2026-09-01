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
     * 输入结构，描述调用 Tool 所需的参数（参数名 → 参数说明/类型）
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
