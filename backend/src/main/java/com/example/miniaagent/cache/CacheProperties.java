package com.example.miniaagent.cache;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 缓存配置（{@code app.cache.*}）
 * <p>
 * {@code enabled=false} 时所有缓存调用直接短路，便于在 Redis 不可用的环境跑通主链路。
 */
@Data
@ConfigurationProperties(prefix = "app.cache")
public class CacheProperties {

    /**
     * 是否启用 Redis 缓存与令牌吊销
     */
    private boolean enabled = true;

    /**
     * 键前缀，多环境共用一个 Redis 时用于隔离
     */
    private String keyPrefix = "mm";

    /**
     * 会话消息缓存时长（分钟）
     * <p>
     * 写入时会主动失效，TTL 只是兜底：防止「别的实例直接改库」这种缓存层看不见的写入
     */
    private int conversationTtlMinutes = 30;

    /**
     * Agent 元数据缓存时长（分钟）
     */
    private int agentTtlMinutes = 10;
}
