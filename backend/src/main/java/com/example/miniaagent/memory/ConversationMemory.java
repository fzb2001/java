package com.example.miniaagent.memory;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 会话记忆（V1 内存实现）
 * <p>
 * 目标：让同一个 conversationId 的多轮对话能够被 LLM 感知。
 * <p>
 * 数据结构：
 * <pre>
 * conversationId ──→ List&lt;Message&gt;
 *   1001 ──→ [user 我叫张三, assistant 你好张三, ...]
 *   1002 ──→ [user 我叫李四, assistant 你好李四]
 * </pre>
 * 不同 conversationId 的记忆完全隔离。
 * <p>
 * 当前仅提供 V1 四个核心方法，不做 Redis / MySQL / 向量 / RAG / 长期记忆。
 */
@Component
public class ConversationMemory {

    /**
     * 会话索引 → 消息列表
     */
    private final Map<String, List<Message>> conversations = new ConcurrentHashMap<>();

    /**
     * 追加一条用户消息
     *
     * @param conversationId 会话 ID
     * @param content        消息内容
     */
    public void addUserMessage(String conversationId, String content) {
        getOrCreateMessages(conversationId).add(new Message("user", content));
    }

    /**
     * 追加一条助手消息
     *
     * @param conversationId 会话 ID
     * @param content        消息内容
     */
    public void addAssistantMessage(String conversationId, String content) {
        getOrCreateMessages(conversationId).add(new Message("assistant", content));
    }

    /**
     * 获取指定会话的完整消息列表（无则返回空列表）
     *
     * @param conversationId 会话 ID
     * @return 消息列表
     */
    public List<Message> getMessages(String conversationId) {
        return getOrCreateMessages(conversationId);
    }

    /**
     * 清空指定会话的记忆
     *
     * @param conversationId 会话 ID
     */
    public void clear(String conversationId) {
        conversations.remove(conversationId);
    }

    /**
     * 获取会话消息列表，不存在时创建（ConcurrentHashMap.computeIfAbsent 原子操作）
     */
    private List<Message> getOrCreateMessages(String conversationId) {
        return conversations.computeIfAbsent(conversationId, key -> new ArrayList<>());
    }
}
