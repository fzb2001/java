package com.example.miniaagent.context;

import com.example.miniaagent.memory.Message;

import java.util.List;

/**
 * ContextWindow 输出（一次 LLM 调用所需的上下文，按规定顺序组织）
 *
 * @param systemPrompt      系统提示词
 * @param conversationSummary 会话长期记忆摘要（可能为空）
 * @param historyMessages   最近的历史消息（时间正序，最多 max-history-messages 条）
 * @param currentUserInput  当前用户输入
 */
public record ContextWindowResult(
        String systemPrompt,
        String conversationSummary,
        List<Message> historyMessages,
        String currentUserInput) {
}
