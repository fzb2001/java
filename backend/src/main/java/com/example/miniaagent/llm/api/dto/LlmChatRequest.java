package com.example.miniaagent.llm.api.dto;

import lombok.Data;

/**
 * LLM 对话请求
 */
@Data
public class LlmChatRequest {

    /** 用户输入（必填） */
    private String userInput;

    /** 系统提示词（可选），用于约束模型行为 */
    private String systemPrompt;

    /** 模型标识（可选，对应 mini-agent.llm.models 中的 name），为空使用默认模型 */
    private String model;

    /** 会话 ID（可选）。提供时启用多轮记忆，同一会话的历史对话会被 LLM 感知 */
    private String conversationId;
}
