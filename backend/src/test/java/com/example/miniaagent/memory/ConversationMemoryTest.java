package com.example.miniaagent.memory;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ConversationMemory 单元测试
 * <p>
 * 覆盖：
 * 1. 消息按 user/assistant 顺序追加
 * 2. 不同 conversationId 记忆完全隔离
 * 3. 不存在的会话返回空列表
 * 4. clear 清空指定会话
 */
class ConversationMemoryTest {

    private final ConversationMemory memory = new ConversationMemory();

    @Test
    void addMessages_keepsOrder() {
        memory.addUserMessage("1001", "我叫张三");
        memory.addAssistantMessage("1001", "你好张三");
        memory.addUserMessage("1001", "我叫什么？");

        List<Message> messages = memory.getMessages("1001");
        assertEquals(3, messages.size());
        assertEquals("user", messages.get(0).getRole());
        assertEquals("我叫张三", messages.get(0).getContent());
        assertEquals("assistant", messages.get(1).getRole());
        assertEquals("你好张三", messages.get(1).getContent());
        assertEquals("user", messages.get(2).getRole());
        assertEquals("我叫什么？", messages.get(2).getContent());
    }

    @Test
    void conversations_areIsolated() {
        memory.addUserMessage("1001", "我叫张三");
        memory.addAssistantMessage("1001", "你好张三");
        memory.addUserMessage("1002", "我叫李四");

        List<Message> conv1 = memory.getMessages("1001");
        List<Message> conv2 = memory.getMessages("1002");

        // 1002 不知道张三是谁（记忆隔离）
        assertEquals(1, conv2.size());
        assertEquals("我叫李四", conv2.get(0).getContent());
        assertTrue(conv1.stream().noneMatch(m -> "我叫李四".equals(m.getContent())));
    }

    @Test
    void getMessages_returnsEmptyForUnknownConversation() {
        assertTrue(memory.getMessages("no-such-id").isEmpty());
    }

    @Test
    void clear_removesOnlySpecifiedConversation() {
        memory.addUserMessage("1001", "我叫张三");
        memory.addUserMessage("1002", "我叫李四");

        memory.clear("1001");

        assertTrue(memory.getMessages("1001").isEmpty());
        assertEquals(1, memory.getMessages("1002").size());
    }
}
