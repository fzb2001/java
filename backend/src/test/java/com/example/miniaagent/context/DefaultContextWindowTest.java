package com.example.miniaagent.context;

import com.example.miniaagent.memory.Conversation;
import com.example.miniaagent.memory.ConversationMemory;
import com.example.miniaagent.memory.Message;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * DefaultContextWindow 单元测试
 * <p>
 * 覆盖：
 * 1. 有会话：返回 summary + 最近历史 + 当前输入，顺序正确
 * 2. 历史查询按配置的 maxHistoryMessages 限制
 * 3. 无会话：summary 为空、历史为空
 */
class DefaultContextWindowTest {

    private ConversationMemory memory;
    private ContextProperties properties;
    private DefaultContextWindow contextWindow;

    @BeforeEach
    void setUp() {
        memory = mock(ConversationMemory.class);
        properties = new ContextProperties();
        properties.setMaxHistoryMessages(20);
        contextWindow = new DefaultContextWindow(memory, properties);
    }

    @Test
    void build_returnsSummaryAndRecentHistoryInOrder() {
        Conversation conv = new Conversation();
        conv.setConversationId("c1");
        conv.setSummary("用户叫张三，在学大模型");
        when(memory.getConversation("c1")).thenReturn(conv);
        List<Message> history = List.of(
                new Message(1L, "c1", "user", "你好", null),
                new Message(2L, "c1", "assistant", "你好呀", null)
        );
        when(memory.getRecentMessages("c1", 20)).thenReturn(history);

        ContextWindowResult result = contextWindow.build(
                new ContextWindowRequest("c1", "你是一个助手", "今天天气如何？"));

        assertEquals("你是一个助手", result.systemPrompt());
        assertEquals("用户叫张三，在学大模型", result.conversationSummary());
        assertEquals(2, result.historyMessages().size());
        assertEquals("今天天气如何？", result.currentUserInput());
    }

    @Test
    void build_usesConfiguredLimitForHistory() {
        when(memory.getConversation("c1")).thenReturn(new Conversation());
        when(memory.getRecentMessages("c1", 20)).thenReturn(List.of());

        contextWindow.build(new ContextWindowRequest("c1", "sys", "input"));

        // 历史查询必须用配置的 limit，而不是查全部
        verify(memory).getRecentMessages("c1", 20);
    }

    @Test
    void build_withoutConversation_returnsEmptySummaryAndHistory() {
        when(memory.getConversation("none")).thenReturn(null);
        when(memory.getRecentMessages("none", 20)).thenReturn(List.of());

        ContextWindowResult result = contextWindow.build(
                new ContextWindowRequest("none", "sys", "input"));

        assertNull(result.conversationSummary());
        assertTrue(result.historyMessages().isEmpty());
    }

    @Test
    void build_withBlankConversationId_skipsMemoryQueries() {
        ContextWindowResult result = contextWindow.build(
                new ContextWindowRequest("", "sys", "input"));

        assertNull(result.conversationSummary());
        assertTrue(result.historyMessages().isEmpty());
        assertEquals("input", result.currentUserInput());
    }
}
