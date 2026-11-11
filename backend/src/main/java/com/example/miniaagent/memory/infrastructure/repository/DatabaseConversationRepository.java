package com.example.miniaagent.memory.infrastructure.repository;

import com.example.miniaagent.memory.domain.Conversation;
import com.example.miniaagent.memory.domain.repository.ConversationRepository;
import com.example.miniaagent.memory.infrastructure.mapper.ConversationMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * 会话仓储的数据库实现（MyBatis-Plus）
 */
@Slf4j
@Repository
@RequiredArgsConstructor
public class DatabaseConversationRepository implements ConversationRepository {

    private final ConversationMapper conversationMapper;

    @Override
    public Optional<Conversation> findById(String id) {
        return Optional.ofNullable(conversationMapper.selectById(id));
    }

    @Override
    public void insert(Conversation conversation) {
        log.debug("Insert conversation: id={}", conversation.getId());
        conversationMapper.insert(conversation);
    }

    @Override
    public int update(Conversation conversation) {
        log.debug("Update conversation: id={}", conversation.getId());
        return conversationMapper.updateById(conversation);
    }
}
