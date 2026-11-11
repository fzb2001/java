package com.example.miniaagent.memory.infrastructure.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.miniaagent.memory.domain.ChatMessage;
import com.example.miniaagent.memory.domain.repository.ChatMessageRepository;
import com.example.miniaagent.memory.infrastructure.mapper.ChatMessageMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 会话消息仓储的数据库实现（MyBatis-Plus）
 */
@Slf4j
@Repository
@RequiredArgsConstructor
public class DatabaseChatMessageRepository implements ChatMessageRepository {

    /**
     * 单次查询上限，防止异常配置导致一次加载过多消息
     */
    private static final int MAX_LIMIT = 200;

    private final ChatMessageMapper chatMessageMapper;

    @Override
    public void insert(ChatMessage message) {
        log.debug("Insert chat message: conversationId={}, role={}", message.getConversationId(), message.getRole());
        chatMessageMapper.insert(message);
    }

    @Override
    public List<ChatMessage> findRecent(String conversationId, int limit) {
        int safeLimit = Math.min(Math.max(limit, 1), MAX_LIMIT);
        // 先按 id 倒序取最近 N 条，再翻转为正序（旧 → 新）
        List<ChatMessage> rows = chatMessageMapper.selectList(new LambdaQueryWrapper<ChatMessage>()
                .eq(ChatMessage::getConversationId, conversationId)
                .orderByDesc(ChatMessage::getId)
                .last("LIMIT " + safeLimit));

        List<ChatMessage> ordered = new ArrayList<>(rows);
        Collections.reverse(ordered);
        return ordered;
    }
}
