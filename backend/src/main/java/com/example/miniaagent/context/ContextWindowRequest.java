package com.example.miniaagent.context;

/**
 * ContextWindow 输入
 *
 * @param conversationId  会话 ID（可为空，为空表示无记忆的单轮）
 * @param systemPrompt    系统提示词
 * @param currentUserInput 当前用户输入
 */
public record ContextWindowRequest(
        String conversationId,
        String systemPrompt,
        String currentUserInput) {
}
