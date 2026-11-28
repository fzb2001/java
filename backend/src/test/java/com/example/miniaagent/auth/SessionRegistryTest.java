package com.example.miniaagent.auth;

import com.example.miniaagent.cache.CacheKeys;
import com.example.miniaagent.cache.CacheProperties;
import com.example.miniaagent.cache.RedisCache;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 单账号单会话
 * <p>
 * 三个关键语义：
 * 1. 登录写入的 TTL 必须与令牌剩余有效期一致（否则会出现「令牌还有效但会话记录已过期」）
 * 2. jti 不一致即拒绝
 * 3. 没有记录时放行（Redis 故障/重启不能让所有人掉线）
 */
class SessionRegistryTest {

    private RedisCache cache;
    private AuthProperties properties;
    private SessionRegistry registry;

    @BeforeEach
    void setUp() {
        cache = mock(RedisCache.class);
        when(cache.isEnabled()).thenReturn(true);

        CacheProperties cacheProperties = new CacheProperties();
        cacheProperties.setKeyPrefix("mm");

        properties = new AuthProperties();
        properties.setSingleSessionEnabled(true);

        registry = new SessionRegistry(cache, new CacheKeys(cacheProperties), properties);
    }

    @Test
    void register_writesJtiWithRemainingTtl() {
        IssuedToken token = new IssuedToken("token-abc", "jti-1", Instant.now().plusSeconds(3600));

        registry.register(7L, token);

        ArgumentCaptor<Duration> ttl = ArgumentCaptor.forClass(Duration.class);
        verify(cache).putRaw(eq("mm:auth:session:7"), eq("jti-1"), ttl.capture());
        assertTrue(ttl.getValue().toSeconds() > 3500 && ttl.getValue().toSeconds() <= 3600,
                "TTL 应等于令牌剩余有效期，不能写死");
    }

    @Test
    void register_expiredToken_skips() {
        IssuedToken expired = new IssuedToken("token-abc", "jti-1", Instant.now().minusSeconds(1));

        registry.register(7L, expired);

        verify(cache, never()).putRaw(any(), any(), any());
    }

    @Test
    void register_disabled_isNoop() {
        properties.setSingleSessionEnabled(false);

        registry.register(7L, new IssuedToken("t", "jti-1", Instant.now().plusSeconds(60)));

        verifyNoInteractions(cache);
    }

    @Test
    void isCurrent_matchingJti_returnsTrue() {
        when(cache.getRaw("mm:auth:session:7")).thenReturn(Optional.of("jti-1"));

        assertTrue(registry.isCurrent(7L, "jti-1"));
    }

    @Test
    void isCurrent_otherJti_returnsFalse() {
        when(cache.getRaw("mm:auth:session:7")).thenReturn(Optional.of("jti-2"));

        assertFalse(registry.isCurrent(7L, "jti-1"));
    }

    @Test
    void isCurrent_noRecord_failsOpen() {
        when(cache.getRaw("mm:auth:session:7")).thenReturn(Optional.empty());

        // Redis 重启、键过期都会走到这里；返回 false 会让所有在线用户一起掉线
        assertTrue(registry.isCurrent(7L, "jti-1"));
    }

    @Test
    void isCurrent_blankTokenId_failsOpenWithoutCacheHit() {
        assertTrue(registry.isCurrent(7L, ""));

        // 只允许查询「功能是否启用」，不应真的去读会话键
        verify(cache, never()).getRaw(any());
    }

    @Test
    void isCurrent_disabled_returnsTrue() {
        properties.setSingleSessionEnabled(false);

        assertTrue(registry.isCurrent(7L, "whatever"));
    }

    @Test
    void register_usesSameKeyAsIsCurrent() {
        when(cache.getRaw("mm:auth:session:7")).thenReturn(Optional.of("jti-9"));
        registry.register(7L, new IssuedToken("t", "jti-9", Instant.now().plusSeconds(60)));

        // 写入与读取必须是同一个键，否则「登记成功但永远不匹配」
        assertTrue(registry.isCurrent(7L, "jti-9"));
        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        verify(cache).putRaw(key.capture(), eq("jti-9"), any());
        assertEquals("mm:auth:session:7", key.getValue());
    }
}
