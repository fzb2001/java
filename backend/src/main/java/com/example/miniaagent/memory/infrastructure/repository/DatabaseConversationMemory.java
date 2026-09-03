package com.example.miniaagent.memory.infrastructure.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.example.miniaagent.memory.Conversation;
import com.example.miniaagent.memory.ConversationMemory;
import com.example.miniaagent.memory.Message;
import com.example.miniaagent.memory.infrastructure.mapper.ConversationMapper;
import com.example.miniaagent.memory.infrastructure.mapper.MessageMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

/**
 * ConversationMemory 的 MySQL 实现（V2 持久化）
 * <p>
 * 流程：ConversationMemory → Mapper → MySQL。
 * 数据落到 conversation / message 两张表，程序重启后记忆可恢复。
 */
@Slf4j
@Repository
@RequiredArgsConstructor
public class DatabaseConversationMemory implements ConversationMemory {

    private final ConversationMapper conversationMapper;
    private final MessageMapper messageMapper;

    @Override
    public void addUserMessage(String conversationId, String content) {
        ensureConversation(conversationId, content);
        Message message = new Message();
        message.setConversationId(conversationId);
        message.setRole("user");
        message.setContent(content);
        message.setCreatedAt(LocalDateTime.now());
        messageMapper.insert(message);
        log.debug("Saved user message to conversation {}", conversationId);
    }

    @Override
    public void addAssistantMessage(String conversationId, String content) {
        ensureConversation(conversationId, null);
        Message message = new Message();
        message.setConversationId(conversationId);
        message.setRole("assistant");
        message.setContent(content);
        message.setCreatedAt(LocalDateTime.now());
        messageMapper.insert(message);
        log.debug("Saved assistant message to conversation {}", conversationId);
    }

    @Override
    public List<Message> getMessages(String conversationId) {
        return messageMapper.selectList(new LambdaQueryWrapper<Message>()
                .eq(Message::getConversationId, conversationId)
                .orderByAsc(Message::getId));
    }

    @Override
    public List<Conversation> listConversations() {
        return conversationMapper.selectList(new LambdaQueryWrapper<Conversation>()
                .orderByDesc(Conversation::getUpdatedAt));
    }

    @Override
    public Conversation getConversation(String conversationId) {
        return conversationMapper.selectOne(new LambdaQueryWrapper<Conversation>()
                .eq(Conversation::getConversationId, conversationId));
    }

    @Override
    public List<Message> getMessagesAfter(String conversationId, Long afterId) {
        LambdaQueryWrapper<Message> wrapper = new LambdaQueryWrapper<Message>()
                .eq(Message::getConversationId, conversationId)
                .orderByAsc(Message::getId);
        if (afterId != null) {
            wrapper.gt(Message::getId, afterId);
        }
        return messageMapper.selectList(wrapper);
    }

    @Override
    public long countMessagesAfter(String conversationId, Long afterId) {
        LambdaQueryWrapper<Message> wrapper = new LambdaQueryWrapper<Message>()
                .eq(Message::getConversationId, conversationId);
        if (afterId != null) {
            wrapper.gt(Message::getId, afterId);
        }
        Long count = messageMapper.selectCount(wrapper);
        return count == null ? 0L : count;
    }

    @Override
    public List<Message> getRecentMessages(String conversationId, int limit) {
        if (limit <= 0) {
            return List.of();
        }
        // 数据库直接 LIMIT：倒序取最近 limit 条
        List<Message> recent = messageMapper.selectList(new LambdaQueryWrapper<Message>()
                .eq(Message::getConversationId, conversationId)
                .orderByDesc(Message::getId)
                .last("LIMIT " + limit));
        // 恢复为时间正序后再交给上层
        java.util.Collections.reverse(recent);
        return recent;
    }

    @Override
    public void rename(String conversationId, String title) {
        if (title == null || title.isBlank()) {
            return;
        }
        Conversation update = new Conversation();
        update.setTitle(title);
        update.setUpdatedAt(LocalDateTime.now());
        conversationMapper.update(update, new LambdaUpdateWrapper<Conversation>()
                .eq(Conversation::getConversationId, conversationId));
        log.debug("Renamed conversation {} to {}", conversationId, title);
    }

    @Override
    public void updateSummary(String conversationId, String summary, Long summaryMessageId) {
        if (summary == null && summaryMessageId == null) {
            return;
        }
        Conversation update = new Conversation();
        update.setSummary(summary);
        update.setSummaryMessageId(summaryMessageId);
        update.setUpdatedAt(LocalDateTime.now());
        conversationMapper.update(update, new LambdaUpdateWrapper<Conversation>()
                .eq(Conversation::getConversationId, conversationId));
        log.debug("Updated summary for conversation {} (summaryMessageId={})", conversationId, summaryMessageId);
    }

    @Override
    public void clear(String conversationId) {
        messageMapper.delete(new LambdaQueryWrapper<Message>()
                .eq(Message::getConversationId, conversationId));
        conversationMapper.delete(new LambdaQueryWrapper<Conversation>()
                .eq(Conversation::getConversationId, conversationId));
        log.debug("Cleared conversation {}", conversationId);
    }

    /**
     * 确保会话存在（不存在则创建，标题取首条用户消息前 50 字）
     */
    private void ensureConversation(String conversationId, String firstContent) {
        Long count = conversationMapper.selectCount(new LambdaQueryWrapper<Conversation>()
                .eq(Conversation::getConversationId, conversationId));
        if (count != null && count > 0) {
            return;
        }
        Conversation conversation = new Conversation();
        conversation.setConversationId(conversationId);
        conversation.setTitle(firstContent != null && !firstContent.isBlank() ? truncate(firstContent) : null);
        conversation.setCreatedAt(LocalDateTime.now());
        conversation.setUpdatedAt(LocalDateTime.now());
        conversationMapper.insert(conversation);
        log.debug("Created conversation {}", conversationId);
    }

    private String truncate(String s) {
        return s.length() > 50 ? s.substring(0, 50) + "…" : s;
    }
}
