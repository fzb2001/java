package com.example.miniaagent.llm;

import java.util.List;

/**
 * LLM 响应模型
 * <p>
 * LLM 可能返回普通文本回答，也可能返回 Tool Call。
 */
public record LlmResponse(String content, List<ToolCall> toolCalls) {

    /**
     * 是否包含 Tool Call
     *
     * @return true=需要执行工具
     */
    public boolean hasToolCalls() {
        return toolCalls != null && !toolCalls.isEmpty();
    }
}
