package com.example.miniaagent.memory.domain.repository;

import com.example.miniaagent.memory.domain.ChatMessage;

import java.util.List;

/**
 * 会话消息仓储
 * <p>
 * 消息只追加、不修改；查询主要围绕「某会话最近 N 条」展开。
 */
public interface ChatMessageRepository {

    /**
     * 追加一条消息
     *
     * @param message 消息
     */
    void insert(ChatMessage message);

    /**
     * 查询某会话最近 N 条消息
     *
     * @param conversationId 会话 ID
     * @param limit          最大条数
     * @return 按时间正序（旧 → 新）排列的消息
     */
    List<ChatMessage> findRecent(String conversationId, int limit);
}
