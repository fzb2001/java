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
}
