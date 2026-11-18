package com.example.miniaagent.tool;

import com.example.miniaagent.tool.model.ToolMetadata;

import java.util.Map;

/**
 * Tool 接口
 * <p>
 * 表示一个可执行的具体工具能力，是 Capability（能力域）下的具体实现（见 docs/design/tool.md）。
 * Tool 提供实际执行能力，如 Database、HTTP、SNMP、MQTT、File 等。
 * <p>
 * Tool 与 Tool Metadata 分离（ADR-005）：
 * - {@link #getMetadata()}：向决策层（V1 规则 / 未来 LLM）描述"这个工具怎么做"，不含实例
 * - {@link #getAction()}：该 Tool 服务的能力单元标识（Action），用于 Action→Tool 的 V1 规则匹配
 * - {@link #execute(Map)}：实际执行
 * <p>
 * 符合 AP-015: Tool 负责提供具体能力
 * 符合 AP-033: Action 与 Tool 分离
 */
public interface Tool {

    /**
     * 获取该 Tool 服务的能力单元标识（Action）
     * <p>
     * 例如 "QUERY_METRIC"、"SEND_EMAIL"。Tool Registry 据此进行 Action→Capability 匹配。
     *
     * @return 能力单元标识
     */
    String getAction();

    /**
     * 获取工具元数据（Tool Metadata）
     * <p>
     * 描述 toolId / name / type / description / inputSchema / outputSchema / permission，
     * 供决策层在选定 Capability 后选择具体 Tool。
     *
     * @return 工具元数据
     */
    ToolMetadata getMetadata();

    /**
     * 执行工具
     *
     * @param input 输入参数，键为参数名，值为参数值
     * @return 执行结果
     */
    Object execute(Map<String, Object> input);
}
