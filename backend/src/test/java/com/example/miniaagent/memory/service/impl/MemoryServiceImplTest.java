package com.example.miniaagent.memory.service.impl;

import com.example.miniaagent.agent.domain.ConversationTurn;
import com.example.miniaagent.memory.cache.ConversationCache;
import com.example.miniaagent.memory.config.MemoryProperties;
import com.example.miniaagent.memory.domain.ChatMessage;
import com.example.miniaagent.memory.domain.Conversation;
import com.example.miniaagent.memory.domain.repository.ChatMessageRepository;
import com.example.miniaagent.memory.domain.repository.ConversationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * MemoryServiceImpl 单元测试
 * <p>
 * 覆盖：窗口加载与顺序、缓存命中与回源、写入即失效、懒创建与标题截断。
 * 全部 mock 仓储与缓存，不依赖数据库与 Redis。
 */
class MemoryServiceImplTest {

    private ConversationRepository conversationRepository;
    private ChatMessageRepository chatMessageRepository;
    private ConversationCache conversationCache;
    private MemoryProperties properties;
    private MemoryServiceImpl memoryService;

    @BeforeEach
    void setUp() {
        conversationRepository = mock(ConversationRepository.class);
        chatMessageRepository = mock(ChatMessageRepository.class);
        conversationCache = mock(ConversationCache.class);
        properties = new MemoryProperties();
        properties.setWindowSize(10);
        properties.setTitleMaxLength(10);
        memoryService = new MemoryServiceImpl(conversationRepository, chatMessageRepository,
                properties, conversationCache);
    }

    @Test
    void loadWindow_returnsTurnsInOrder() {
        when(chatMessageRepository.findRecent("conv-1", 200)).thenReturn(List.of(
                message("user", "第一轮问题"),
                message("assistant", "第一轮回答")));

        List<ConversationTurn> turns = memoryService.loadWindow("conv-1");

        assertEquals(2, turns.size());
        assertEquals("user", turns.get(0).role());
        assertEquals("第一轮问题", turns.get(0).content());
        assertEquals("assistant", turns.get(1).role());
    }

    @Test
    void loadWindow_blankConversationId_returnsEmptyWithoutQuery() {
        List<ConversationTurn> turns = memoryService.loadWindow("  ");

        assertEquals(0, turns.size());
        verifyNoInteractions(conversationRepository, chatMessageRepository, conversationCache);
    }

    @Test
    void loadWindow_slicesLatestMessagesByWindowSize() {
        properties.setWindowSize(2);
        when(chatMessageRepository.findRecent("conv-1", 200)).thenReturn(List.of(
                message("user", "很早的问题"),
                message("assistant", "很早的回答"),
                message("user", "最近的问题"),
                message("assistant", "最近的回答")));

        List<ConversationTurn> turns = memoryService.loadWindow("conv-1");

        assertEquals(2, turns.size(), "窗口只取最近 N 条，不是最早 N 条");
        assertEquals("最近的问题", turns.get(0).content());
        assertEquals("最近的回答", turns.get(1).content());
    }

    @Test
    void loadWindow_cacheHit_skipsDatabase() {
        when(conversationCache.find("conv-1")).thenReturn(Optional.of(List.of(
                message("user", "缓存里的问题"),
                message("assistant", "缓存里的回答"))));

        List<ConversationTurn> turns = memoryService.loadWindow("conv-1");

        assertEquals(2, turns.size());
        assertEquals("缓存里的问题", turns.get(0).content());
        verifyNoInteractions(chatMessageRepository);
    }

    @Test
    void loadWindow_cacheMiss_populatesCacheWithFullList() {
        List<ChatMessage> rows = List.of(message("user", "问题"), message("assistant", "回答"));
        when(chatMessageRepository.findRecent("conv-1", 200)).thenReturn(rows);

        memoryService.loadWindow("conv-1");

        // 缓存的是「最多 200 条原始消息」，而不是窗口里的 10 条：
        // 前端展示要 50 条时可以直接复用同一份缓存
        verify(conversationCache).put("conv-1", rows);
    }

    @Test
    void appendUserMessage_createsConversationWithTruncatedTitle() {
        when(conversationRepository.findById("conv-1")).thenReturn(Optional.empty());

        memoryService.appendUserMessage("conv-1", 1L, "u-001",
                "这是一条超过十个字的用户消息内容", "trace-a");

        ArgumentCaptor<Conversation> conversationCaptor = ArgumentCaptor.forClass(Conversation.class);
        verify(conversationRepository).insert(conversationCaptor.capture());
        Conversation created = conversationCaptor.getValue();
        assertEquals("conv-1", created.getId());
        assertEquals(1L, created.getAgentId().longValue());
        assertEquals("u-001", created.getUserId());
        assertEquals(10, created.getTitle().length(), "标题应按配置截断");
        assertNotNull(created.getCreateTime());

        ArgumentCaptor<ChatMessage> messageCaptor = ArgumentCaptor.forClass(ChatMessage.class);
        verify(chatMessageRepository).insert(messageCaptor.capture());
        assertEquals("user", messageCaptor.getValue().getRole());
        assertEquals("trace-a", messageCaptor.getValue().getTraceId());
    }

    @Test
    void appendUserMessage_evictsConversationCache() {
        when(conversationRepository.findById("conv-1")).thenReturn(Optional.of(new Conversation()));

        memoryService.appendUserMessage("conv-1", 1L, "u-001", "新消息", "trace-b");

        // 不失效的话，本次执行加载窗口时会漏掉刚写入的这条用户消息
        verify(conversationCache).evict("conv-1");
    }

    @Test
    void appendAssistantMessage_evictsConversationCache() {
        when(conversationRepository.findById("conv-1")).thenReturn(Optional.of(new Conversation()));

        memoryService.appendAssistantMessage("conv-1", 1L, "u-001", "助手回答", "trace-c");

        verify(conversationCache).evict("conv-1");
    }

    @Test
    void appendUserMessage_existingConversation_keepsTitleAndTouchesUpdateTime() {
        Conversation existing = new Conversation();
        existing.setId("conv-1");
        existing.setTitle("原标题");
        when(conversationRepository.findById("conv-1")).thenReturn(Optional.of(existing));

        memoryService.appendUserMessage("conv-1", 1L, "u-001", "新消息", "trace-b");

        ArgumentCaptor<Conversation> captor = ArgumentCaptor.forClass(Conversation.class);
        verify(conversationRepository).update(captor.capture());
        assertEquals("原标题", captor.getValue().getTitle(), "已有会话不应覆盖标题");
        assertNotNull(captor.getValue().getUpdateTime());
        verify(conversationRepository, never()).insert(any());
    }

    @Test
    void appendAssistantMessage_createsConversationWithoutTitle() {
        when(conversationRepository.findById("conv-1")).thenReturn(Optional.empty());

        memoryService.appendAssistantMessage("conv-1", 1L, "u-001", "助手回答", "trace-c");

        ArgumentCaptor<Conversation> captor = ArgumentCaptor.forClass(Conversation.class);
        verify(conversationRepository).insert(captor.capture());
        assertNull(captor.getValue().getTitle());
    }

    @Test
    void appendMessage_blankInput_isNoop() {
        memoryService.appendUserMessage(" ", 1L, "u-001", "内容", "trace-d");
        memoryService.appendUserMessage("conv-1", 1L, "u-001", " ", "trace-d");
        memoryService.appendAssistantMessage(null, 1L, "u-001", "内容", "trace-d");

        verifyNoInteractions(conversationRepository, chatMessageRepository, conversationCache);
    }

    @Test
    void listMessages_returnsLatestMessagesUpToLimit() {
        when(chatMessageRepository.findRecent("conv-1", 200)).thenReturn(List.of(
                message("user", "问题1"), message("assistant", "结论1"),
                message("user", "问题2"), message("assistant", "结论2")));

        List<ChatMessage> messages = memoryService.listMessages("conv-1", 2);

        assertEquals(2, messages.size());
        assertEquals("问题2", messages.get(0).getContent());
        assertEquals("结论2", messages.get(1).getContent());
    }

    @Test
    void listMessages_nonPositiveLimit_usesDefault50() {
        when(chatMessageRepository.findRecent("conv-1", 200)).thenReturn(messages(60));

        assertEquals(50, memoryService.listMessages("conv-1", 0).size());
    }

    @Test
    void listMessages_limitOverCap_isClampedTo200() {
        when(chatMessageRepository.findRecent("conv-1", 200)).thenReturn(messages(200));

        assertEquals(200, memoryService.listMessages("conv-1", 10_000).size());
    }

    @Test
    void listMessages_blankConversationId_returnsEmptyWithoutQuery() {
        assertEquals(0, memoryService.listMessages("  ", 20).size());

        verifyNoInteractions(conversationRepository, chatMessageRepository);
    }

    private ChatMessage message(String role, String content) {
        ChatMessage message = new ChatMessage();
        message.setConversationId("conv-1");
        message.setRole(role);
        message.setContent(content);
        return message;
    }

    private List<ChatMessage> messages(int count) {
        List<ChatMessage> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            list.add(message(i % 2 == 0 ? "user" : "assistant", "消息-" + i));
        }
        return list;
    }
}
