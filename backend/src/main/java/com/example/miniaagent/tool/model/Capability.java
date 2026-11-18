package com.example.miniaagent.tool.model;

import com.example.miniaagent.tool.Tool;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * Capability（能力域）
 * <p>
 * Tool Registry 的一级管理对象（见 docs/design/tool.md）。
 * Capability 描述"系统具备什么类型的能力"，其下挂载多个实现同一能力的 Tool。
 * <p>
 * 结构：
 * Capability
 * ├── metadata（CapabilityMetadata：capabilityId / name / description / type）
 * └── tools（该能力域下所有 Tool 的集合）
 * <p>
 * 符合 AP-015: Tool 负责提供具体能力
 * 符合 AP-033: Action 与 Tool 分离
 */
@Data
public class Capability {

    /**
     * 能力元数据，用于描述"这个能力域能做什么"
     */
    private CapabilityMetadata metadata;

    /**
     * 该 Capability 下所有 Tool 的集合（同一能力可有多个不同实现）
     */
    private final List<Tool> tools = new ArrayList<>();

    /**
     * 添加 Tool 到该能力域
     *
     * @param tool 具体工具
     * @return Capability 实例，支持链式调用
     */
    public Capability addTool(Tool tool) {
        this.tools.add(tool);
        return this;
    }

    /**
     * 按 toolId 查找 Tool 实例
     *
     * @param toolId 工具唯一标识
     * @return Tool 实例，不存在返回 null
     */
    public Tool findTool(String toolId) {
        if (toolId == null) {
            return null;
        }
        return tools.stream()
                .filter(t -> toolId.equals(t.getMetadata().getToolId()))
                .findFirst()
                .orElse(null);
    }
}
