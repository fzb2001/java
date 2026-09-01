package com.example.miniaagent.tool.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * 能力元数据（Capability Metadata）
 * <p>
 * 描述一个能力域"能做什么"，供决策层（V1 规则 / 未来 LLM）理解与选择。
 * <p>
 * 与 Tool 实例分离，决策层只接收 Metadata，不接收 Java Tool 实例（ADR-005）。
 * <p>
 * 符合 AP-015: Tool 负责提供具体能力
 * 符合 AP-033: Action 与 Tool 分离
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CapabilityMetadata {

    /**
     * 能力唯一标识，如 "metric-analysis" / "device" / "database"
     */
    private String capabilityId;

    /**
     * 能力名称，如 "服务器指标分析"
     */
    private String name;

    /**
     * 能力描述，告诉决策层这个能力域能解决什么问题
     */
    private String description;

    /**
     * 能力类型，用于分类与匹配
     */
    private String type;

    /**
     * 输入结构描述（可选），描述该能力域整体需要的输入
     */
    private Map<String, Object> inputSchema;
}
