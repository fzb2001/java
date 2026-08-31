package com.example.miniaagent.tool;

import java.util.Map;

/**
 * Tool 接口
 * <p>
 * 表示一个可执行的工具能力。
 * Tool 提供实际执行能力，如 Database、HTTP、SNMP、MQTT、File 等。
 * <p>
 * 符合 AP-015: Tool 负责提供具体能力
 * 符合 AP-033: Action 与 Tool 分离
 */
public interface Tool {

    /**
     * 获取工具标识
     *
     * @return 工具标识，如 "QUERY_METRIC"、"SEND_EMAIL"
     */
    String getAction();

    /**
     * 获取工具描述
     *
     * @return 工具描述，用于 Planner 选择工具时参考
     */
    String getDescription();

    /**
     * 执行工具
     *
     * @param input 输入参数，键为参数名，值为参数值
     * @return 执行结果
     */
    Object execute(Map<String, Object> input);
}