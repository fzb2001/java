package com.example.miniaagent.toolcalling;

import java.util.Map;

/**
 * Tool 接口：真正执行业务能力的抽象
 * <p>
 * 职责：
 * - 提供 ToolDefinition（能力描述）
 * - 接收实际参数并执行业务
 * - 返回 ToolResult
 * <p>
 * Tool 不负责 LLM、Tool Call 解析、Registry、Agent Loop、Prompt 拼接。
 */
public interface Tool {

    /**
     * 工具能力描述
     *
     * @return ToolDefinition
     */
    ToolDefinition getDefinition();

    /**
     * 执行工具
     *
     * @param arguments 实际参数（来自 LLM 的 Tool Call）
     * @return 执行结果
     */
    ToolResult execute(Map<String, Object> arguments);
}
