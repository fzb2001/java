package com.example.miniaagent.context;

import com.example.miniaagent.memory.Conversation;
import com.example.miniaagent.memory.ConversationMemory;
import com.example.miniaagent.memory.Message;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * ContextWindow 默认实现
 * <p>
 * 上下文顺序：System Prompt → Conversation Summary → Recent Messages → Current User Input。
 * 历史消息只取最近 max-history-messages 条（由 ConversationMemory 在数据库层 LIMIT）。
 * <p>
 * 依赖方向：ContextWindow → ConversationMemory（不依赖 LlmClient）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DefaultContextWindow implements ContextWindow {

    private final ConversationMemory memory;
    private final ContextProperties properties;

    @Override
    public ContextWindowResult build(ContextWindowRequest request) {
        String conversationId = request.conversationId();
        String systemPrompt = request.systemPrompt();
        String currentUserInput = request.currentUserInput();

        boolean hasConversation = conversationId != null && !conversationId.isBlank();

        String summary = null;
        List<Message> history = List.of();
        if (hasConversation) {
            Conversation conversation = memory.getConversation(conversationId);
            if (conversation != null) {
                summary = conversation.getSummary();
            }
            history = memory.getRecentMessages(conversationId, properties.getMaxHistoryMessages());
        }

        return new ContextWindowResult(systemPrompt, summary, history, currentUserInput);
    }
}
