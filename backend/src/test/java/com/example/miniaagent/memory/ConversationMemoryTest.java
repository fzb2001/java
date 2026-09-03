package com.example.miniaagent.memory;

import com.example.miniaagent.memory.infrastructure.mapper.ConversationMapper;
import com.example.miniaagent.memory.infrastructure.mapper.MessageMapper;
import com.example.miniaagent.memory.infrastructure.repository.DatabaseConversationMemory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * DatabaseConversationMemory 单元测试（Mockito 模拟 Mapper）
 * <p>
 * 覆盖：
 * 1. 用户/助手消息按角色落库
 * 2. 会话不存在时自动创建（首次）
 * 3. 会话已存在时不重复创建
 * 4. getMessages 按会话查询
 * 5. clear 删除消息与会话
 */
class ConversationMemoryTest {

    private ConversationMapper conversationMapper;
    private MessageMapper messageMapper;
    private DatabaseConversationMemory memory;

    @BeforeEach
    void setUp() {
        conversationMapper = mock(ConversationMapper.class);
        messageMapper = mock(MessageMapper.class);
        memory = new DatabaseConversationMemory(conversationMapper, messageMapper);
    }

    @Test
    void addUserMessage_createsConversationAndInsertsUserMessage() {
        when(conversationMapper.selectCount(any())).thenReturn(0L);

        memory.addUserMessage("c1001", "我叫张三");

        // 会话创建
        ArgumentCaptor<Conversation> convCaptor = ArgumentCaptor.forClass(Conversation.class);
        verify(conversationMapper).insert(convCaptor.capture());
        assertEquals("c1001", convCaptor.getValue().getConversationId());
        assertEquals("我叫张三", convCaptor.getValue().getTitle());

        // 消息落库（role=user）
        ArgumentCaptor<Message> msgCaptor = ArgumentCaptor.forClass(Message.class);
        verify(messageMapper).insert(msgCaptor.capture());
        assertEquals("c1001", msgCaptor.getValue().getConversationId());
        assertEquals("user", msgCaptor.getValue().getRole());
        assertEquals("我叫张三", msgCaptor.getValue().getContent());
    }

    @Test
    void addAssistantMessage_doesNotRecreateExistingConversation() {
        when(conversationMapper.selectCount(any())).thenReturn(1L);

        memory.addAssistantMessage("c1001", "你好张三");

        verify(conversationMapper, never()).insert(any());

        ArgumentCaptor<Message> msgCaptor = ArgumentCaptor.forClass(Message.class);
        verify(messageMapper).insert(msgCaptor.capture());
        assertEquals("assistant", msgCaptor.getValue().getRole());
        assertEquals("你好张三", msgCaptor.getValue().getContent());
    }

    @Test
    void getMessages_queriesByConversationId() {
        when(messageMapper.selectList(any())).thenReturn(List.of(
                new Message(1L, "c1001", "user", "我叫张三", null),
                new Message(2L, "c1001", "assistant", "你好张三", null)
        ));

        List<Message> messages = memory.getMessages("c1001");

        assertEquals(2, messages.size());
        assertEquals("user", messages.get(0).getRole());
        assertEquals("我叫张三", messages.get(0).getContent());
    }

    @Test
    void getMessages_returnsEmptyForUnknownConversation() {
        when(messageMapper.selectList(any())).thenReturn(List.of());
        assertTrue(memory.getMessages("no-such-id").isEmpty());
    }

    @Test
    void clear_deletesMessagesAndConversation() {
        memory.clear("c1001");

        verify(messageMapper).delete(any());
        verify(conversationMapper).delete(any());
    }

    @Test
    void updateSummary_updatesConversationSummary() {
        memory.updateSummary("c1001", "用户叫张三，喜欢 Java", 10L);

        ArgumentCaptor<Conversation> captor = ArgumentCaptor.forClass(Conversation.class);
        verify(conversationMapper).update(captor.capture(), any());
        assertEquals("用户叫张三，喜欢 Java", captor.getValue().getSummary());
        assertEquals(10L, captor.getValue().getSummaryMessageId());
    }

    @Test
    void getRecentMessages_reversesDescQueryToAscending() {
        // 模拟数据库倒序返回（id 大的在前），用可变 List
        when(messageMapper.selectList(any())).thenReturn(new java.util.ArrayList<>(List.of(
                new Message(5L, "c1", "assistant", "第五", null),
                new Message(4L, "c1", "user", "第四", null),
                new Message(3L, "c1", "assistant", "第三", null)
        )));

        List<Message> recent = memory.getRecentMessages("c1", 3);

        // 恢复为时间正序
        assertEquals(3L, recent.get(0).getId());
        assertEquals(4L, recent.get(1).getId());
        assertEquals(5L, recent.get(2).getId());
        verify(messageMapper).selectList(any());
    }

    @Test
    void getRecentMessages_nonPositiveLimitReturnsEmpty() {
        assertTrue(memory.getRecentMessages("c1", 0).isEmpty());
        assertTrue(memory.getRecentMessages("c1", -1).isEmpty());
    }
}
