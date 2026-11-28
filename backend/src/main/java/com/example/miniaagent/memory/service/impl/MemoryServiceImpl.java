package com.example.miniaagent.memory.service.impl;

import com.example.miniaagent.agent.domain.ConversationTurn;
import com.example.miniaagent.memory.cache.ConversationCache;
import com.example.miniaagent.memory.config.MemoryProperties;
import com.example.miniaagent.memory.domain.ChatMessage;
import com.example.miniaagent.memory.domain.Conversation;
import com.example.miniaagent.memory.domain.repository.ChatMessageRepository;
import com.example.miniaagent.memory.domain.repository.ConversationRepository;
import com.example.miniaagent.memory.service.MemoryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 记忆服务实现
 * <p>
 * 会话采用懒实例化：首条消息到达时才创建，避免点开面板但没发消息产生空会话。
 * 标题当前取首条用户消息截断，摘要功能上线后再替换为模型生成的标题。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MemoryServiceImpl implements MemoryService {

    private static final String ROLE_USER = "user";
    private static final String ROLE_ASSISTANT = "assistant";

    /**
     * 查询默认条数：一轮问答 2 条，50 条约等于最近 25 轮
     */
    private static final int DEFAULT_QUERY_LIMIT = 50;

    /**
     * 查询条数上限：防止一次拉取整段会话把响应撑大
     */
    private static final int MAX_QUERY_LIMIT = 200;

    private final ConversationRepository conversationRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final MemoryProperties properties;
    private final ConversationCache conversationCache;

    @Override
    public List<ConversationTurn> loadWindow(String conversationId) {
        if (!StringUtils.hasText(conversationId)) {
            return List.of();
        }
        int windowSize = properties.getWindowSize();
        if (windowSize <= 0) {
            return List.of();
        }
        return tail(recentMessages(conversationId), windowSize).stream()
                .map(message -> new ConversationTurn(message.getRole(), message.getContent()))
                .toList();
    }

    @Override
    @Transactional
    public void appendUserMessage(String conversationId, Long agentId, String userId,
                                  String content, String traceId) {
        if (!StringUtils.hasText(conversationId) || !StringUtils.hasText(content)) {
            log.debug("跳过用户消息落库：conversationId 或内容为空");
            return;
        }
        ensureConversation(conversationId, agentId, userId, content);
        insertMessage(conversationId, ROLE_USER, content, traceId);
        // 追加后立刻失效：下一次 loadWindow 必须是新数据，否则模型会漏掉刚说的一句话
        conversationCache.evict(conversationId);
    }

    @Override
    @Transactional
    public void appendAssistantMessage(String conversationId, Long agentId, String userId,
                                       String content, String traceId) {
        if (!StringUtils.hasText(conversationId) || !StringUtils.hasText(content)) {
            log.debug("跳过助手消息落库：conversationId 或内容为空");
            return;
        }
        ensureConversation(conversationId, agentId, userId, null);
        insertMessage(conversationId, ROLE_ASSISTANT, content, traceId);
        conversationCache.evict(conversationId);
    }

    @Override
    public List<ChatMessage> listMessages(String conversationId, int limit) {
        if (!StringUtils.hasText(conversationId)) {
            return List.of();
        }
        int size = limit <= 0 ? DEFAULT_QUERY_LIMIT : Math.min(limit, MAX_QUERY_LIMIT);
        return tail(recentMessages(conversationId), size);
    }

    @Override
    public boolean isAccessibleBy(String conversationId, String userId) {
        if (!StringUtils.hasText(conversationId)) {
            return false;
        }
        return conversationRepository.findById(conversationId)
                .map(conversation -> userId != null && userId.equals(conversation.getUserId()))
                // 会话尚未创建：首条消息还没落库，允许继续（真正的写入会绑定当前用户）
                .orElse(true);
    }

    /**
     * 确保会话存在：不存在则创建（标题取首条用户消息），存在则只刷新最后活跃时间
     */
    private void ensureConversation(String conversationId, Long agentId, String userId, String titleSource) {
        LocalDateTime now = LocalDateTime.now();
        Optional<Conversation> existing = conversationRepository.findById(conversationId);
        if (existing.isPresent()) {
            Conversation conversation = existing.get();
            conversation.setUpdateTime(now);
            if (conversation.getAgentId() == null) {
                conversation.setAgentId(agentId);
            }
            if (conversation.getUserId() == null) {
                conversation.setUserId(userId);
            }
            conversationRepository.update(conversation);
            return;
        }

        Conversation conversation = new Conversation();
        conversation.setId(conversationId);
        conversation.setAgentId(agentId);
        conversation.setUserId(userId);
        conversation.setTitle(truncateTitle(titleSource));
        conversation.setCreateTime(now);
        conversation.setUpdateTime(now);
        try {
            conversationRepository.insert(conversation);
            log.info("创建会话: id={}, agentId={}", conversationId, agentId);
        } catch (DuplicateKeyException e) {
            // 并发首轮请求可能同时创建，主键冲突视为已存在
            log.debug("会话已被并发创建，忽略: id={}", conversationId);
        }
    }

    private void insertMessage(String conversationId, String role, String content, String traceId) {
        ChatMessage message = new ChatMessage();
        message.setConversationId(conversationId);
        message.setRole(role);
        message.setContent(content);
        message.setTraceId(traceId);
        message.setCreateTime(LocalDateTime.now());
        chatMessageRepository.insert(message);
    }

    private String truncateTitle(String text) {
        if (!StringUtils.hasText(text)) {
            return null;
        }
        int maxLength = Math.max(properties.getTitleMaxLength(), 1);
        String normalized = text.trim().replaceAll("\\s+", " ");
        return normalized.length() <= maxLength ? normalized : normalized.substring(0, maxLength);
    }

    /**
     * 取最近消息（先缓存后库）
     * <p>
     * 统一按上限 200 条回源，模型窗口与前端展示都从这份数据里截尾。
     * 空列表也会缓存：新会话在长轮询/多次渲染下会被反复问「有没有历史」，
     * 每次都打库没有必要；真正的首条消息写入时会显式失效。
     *
     * @param conversationId 会话 ID
     * @return 按时间正序的消息
     */
    private List<ChatMessage> recentMessages(String conversationId) {
        Optional<List<ChatMessage>> cached = conversationCache.find(conversationId);
        if (cached.isPresent()) {
            return cached.get();
        }
        List<ChatMessage> rows = chatMessageRepository.findRecent(conversationId, MAX_QUERY_LIMIT);
        conversationCache.put(conversationId, rows);
        return rows;
    }

    /**
     * 取列表尾部 N 条
     * <p>
     * 返回 {@code List.copyOf}：缓存命中的列表会被多个请求共享，
     * 直接交出去等于把内部状态暴露给调用方。
     *
     * @param list 原列表（正序）
     * @param size 需要的条数
     * @param <T>  元素类型
     * @return 尾部 N 条
     */
    private static <T> List<T> tail(List<T> list, int size) {
        if (list == null || list.isEmpty()) {
            return List.of();
        }
        if (size >= list.size()) {
            return List.copyOf(list);
        }
        return List.copyOf(list.subList(list.size() - size, list.size()));
    }
}
