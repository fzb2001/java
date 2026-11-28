package com.example.miniaagent.auth;

import com.example.miniaagent.cache.CacheKeys;
import com.example.miniaagent.cache.CacheProperties;
import com.example.miniaagent.cache.RedisCache;
import com.example.miniaagent.user.domain.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * 令牌吊销
 * <p>
 * 保护两点：TTL 必须按令牌剩余有效期算（不能固定值），
 * 已过期的令牌不需要写黑名单。
 */
class TokenBlacklistTest {

    private RedisCache cache;
    private JwtService jwtService;
    private TokenBlacklist blacklist;

    @BeforeEach
    void setUp() {
        cache = mock(RedisCache.class);

        CacheProperties cacheProperties = new CacheProperties();
        cacheProperties.setKeyPrefix("mm");

        AuthProperties authProperties = new AuthProperties();
        authProperties.setJwtSecret("test-secret-0123456789-0123456789-abcdef");
        authProperties.setTokenTtlHours(2);
        jwtService = new JwtService(authProperties);

        blacklist = new TokenBlacklist(cache, new CacheKeys(cacheProperties), jwtService);
    }

    @Test
    void revoke_validToken_storesJtiWithRemainingTtl() {
        String token = jwtService.issue(user()).token();

        blacklist.revoke(token);

        // 键里带 jti，值任意，TTL 应接近 2 小时但严格小于它
        verify(cache).putRaw(
                org.mockito.ArgumentMatchers.startsWith("mm:auth:revoked:"),
                eq("1"),
                org.mockito.ArgumentMatchers.argThat(ttl ->
                        ttl.compareTo(Duration.ofHours(2)) < 0 && ttl.compareTo(Duration.ofMinutes(119)) > 0));
    }

    @Test
    void revoke_expiredToken_doesNotWrite() {
        AuthProperties expired = new AuthProperties();
        expired.setJwtSecret("test-secret-0123456789-0123456789-abcdef");
        expired.setTokenTtlHours(-1);
        String expiredToken = new JwtService(expired).issue(user()).token();

        blacklist.revoke(expiredToken);

        verify(cache, never()).putRaw(anyString(), any(), any());
    }

    @Test
    void revoke_blankToken_isNoop() {
        blacklist.revoke("  ");

        verifyNoInteractions(cache);
    }

    @Test
    void isRevoked_blankId_returnsFalseWithoutHit() {
        boolean revoked = blacklist.isRevoked("");

        org.junit.jupiter.api.Assertions.assertFalse(revoked);
        verifyNoInteractions(cache);
    }

    @Test
    void isRevoked_checksRedisByJti() {
        org.mockito.Mockito.when(cache.exists("mm:auth:revoked:jti-1")).thenReturn(true);

        org.junit.jupiter.api.Assertions.assertTrue(blacklist.isRevoked("jti-1"));
    }

    private User user() {
        User user = new User();
        user.setId(1L);
        user.setUsername("alice");
        user.setRole("USER");
        return user;
    }
}
