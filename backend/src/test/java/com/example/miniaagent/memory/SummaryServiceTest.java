package com.example.miniaagent.memory;

import com.example.miniaagent.llm.LlmClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * SummaryService 单元测试
 * <p>
 * 使用同步 TaskExecutor（Runnable::run）保证任务内联执行、结果可断言。
 * 覆盖：
 * 1. 达到触发阈值 → 生成增量摘要并更新 summary + summaryMessageId
 * 2. 未达阈值 → 不触发
 * 3. 未启用 → 不触发
 * 4. LLM 失败 → 保留旧值，不更新
 */
class SummaryServiceTest {

    private ConversationMemory memory;
    private LlmClient llmClient;
    private SummaryProperties properties;
    private SummaryService summaryService;

    @BeforeEach
    void setUp() {
        memory = mock(ConversationMemory.class);
        llmClient = mock(LlmClient.class);
        properties = new SummaryProperties();
        properties.setEnabled(true);
        properties.setTriggerRounds(10);
        // 同步执行，便于断言
        summaryService = new SummaryService(memory, llmClient, properties, Runnable::run);
    }

    private List<Message> messages(int count, long lastId) {
        List<Message> list = new ArrayList<>();
        for (long i = lastId - count + 1; i <= lastId; i++) {
            list.add(new Message(i, "c1", "user", "内容" + i, null));
        }
        return list;
    }

    @Test
    void maybeTrigger_generatesIncrementalSummaryWhenThresholdMet() {
        Conversation conv = new Conversation();
        conv.setConversationId("c1");
        conv.setSummaryMessageId(5L);
        when(memory.getConversation("c1")).thenReturn(conv);
        when(memory.countMessagesAfter("c1", 5L)).thenReturn(20L); // = 10 轮
        when(memory.getMessagesAfter("c1", 5L)).thenReturn(messages(20, 25L));
        when(llmClient.chat(anyString(), anyString())).thenReturn("完整新摘要");

        summaryService.maybeTrigger("c1");

        ArgumentCaptor<String> summaryCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Long> idCaptor = ArgumentCaptor.forClass(Long.class);
        verify(memory).updateSummary(anyString(), summaryCaptor.capture(), idCaptor.capture());
        assertEquals("完整新摘要", summaryCaptor.getValue());
        assertEquals(25L, idCaptor.getValue()); // 覆盖到最后一条消息
    }

    @Test
    void maybeTrigger_doesNothingWhenBelowThreshold() {
        Conversation conv = new Conversation();
        conv.setConversationId("c1");
        conv.setSummaryMessageId(null);
        when(memory.getConversation("c1")).thenReturn(conv);
        when(memory.countMessagesAfter("c1", null)).thenReturn(10L); // < 20

        summaryService.maybeTrigger("c1");

        verify(memory, never()).updateSummary(anyString(), any(), any());
        verify(llmClient, never()).chat(anyString(), anyString());
    }

    @Test
    void maybeTrigger_doesNothingWhenDisabled() {
        properties.setEnabled(false);

        summaryService.maybeTrigger("c1");

        verify(memory, never()).getConversation(anyString());
        verify(memory, never()).updateSummary(anyString(), any(), any());
    }

    @Test
    void maybeTrigger_keepsOldValuesWhenLlmFails() {
        Conversation conv = new Conversation();
        conv.setConversationId("c1");
        conv.setSummary("旧摘要");
        conv.setSummaryMessageId(5L);
        when(memory.getConversation("c1")).thenReturn(conv);
        when(memory.countMessagesAfter("c1", 5L)).thenReturn(20L);
        when(memory.getMessagesAfter("c1", 5L)).thenReturn(messages(20, 25L));
        when(llmClient.chat(anyString(), anyString())).thenThrow(new RuntimeException("LLM 挂了"));

        summaryService.maybeTrigger("c1");

        // 失败时保留旧值：不更新 summary / summaryMessageId
        verify(memory, never()).updateSummary(anyString(), any(), any());
    }

    @Test
    void maybeTrigger_ignoresUnknownConversation() {
        when(memory.getConversation("no-such")).thenReturn(null);

        summaryService.maybeTrigger("no-such");

        verify(memory, never()).updateSummary(anyString(), any(), any());
    }
}
