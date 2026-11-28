package com.example.miniaagent.memory.cache;

import com.example.miniaagent.cache.CacheKeys;
import com.example.miniaagent.cache.CacheProperties;
import com.example.miniaagent.cache.RedisCache;
import com.example.miniaagent.memory.domain.ChatMessage;
import com.fasterxml.jackson.core.type.TypeReference;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * 会话消息缓存
 * <p>
 * 缓存的是「最近 200 条原始消息」，而不是某个调用方要的那几条：
 * 模型窗口要 10 条、前端展示要 50/100 条，如果按条数分别缓存，会产生大量近似键，
 * 而且条数一变就全部未命中。缓存一份、按需截尾，命中率才高。
 * <p>
 * 失效策略：消息是只追加的，所以写入方（{@code MemoryServiceImpl}）在落库后直接删键，
 * 下一次读取自然回源。TTL 只是兜底，用来处理「绕过应用直接改库」这类情况。
 */
@Component
@RequiredArgsConstructor
public class ConversationCache {

    /**
     * 必须带泛型：只写 {@code List.class} 会反序列化成 List<LinkedHashMap>
     */
    private static final TypeReference<List<ChatMessage>> MESSAGE_LIST = new TypeReference<>() {
    };

    private final RedisCache cache;
    private final CacheKeys keys;
    private final CacheProperties properties;

    /**
     * 读缓存
     *
     * @param conversationId 会话 ID
     * @return 最近消息；未命中返回 empty
     */
    public Optional<List<ChatMessage>> find(String conversationId) {
        return cache.get(keys.conversationMessages(conversationId), MESSAGE_LIST);
    }

    /**
     * 写缓存
     *
     * @param conversationId 会话 ID
     * @param messages       最近消息（按时间正序）
     */
    public void put(String conversationId, List<ChatMessage> messages) {
        cache.put(keys.conversationMessages(conversationId), messages,
                Duration.ofMinutes(properties.getConversationTtlMinutes()));
    }

    /**
     * 失效
     *
     * @param conversationId 会话 ID
     */
    public void evict(String conversationId) {
        cache.evict(keys.conversationMessages(conversationId));
    }
}
