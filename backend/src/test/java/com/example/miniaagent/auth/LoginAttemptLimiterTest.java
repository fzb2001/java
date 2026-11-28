package com.example.miniaagent.auth;

import com.example.miniaagent.cache.CacheKeys;
import com.example.miniaagent.cache.CacheProperties;
import com.example.miniaagent.cache.RedisCache;
import com.example.miniaagent.common.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 登录失败限流
 * <p>
 * 阈值语义：连续失败达到 N 次后拒绝下一次尝试（第 N 次本身仍然会走校验并返回凭证错误）。
 */
class LoginAttemptLimiterTest {

    private RedisCache cache;
    private LoginAttemptLimiter limiter;

    @BeforeEach
    void setUp() {
        cache = mock(RedisCache.class);
        when(cache.isEnabled()).thenReturn(true);

        CacheProperties cacheProperties = new CacheProperties();
        cacheProperties.setKeyPrefix("mm");

        AuthProperties authProperties = new AuthProperties();
        authProperties.setLoginMaxAttempts(3);
        authProperties.setLoginLockMinutes(15);

        limiter = new LoginAttemptLimiter(cache, new CacheKeys(cacheProperties), authProperties);
    }

    @Test
    void assertAllowed_belowThreshold_passes() {
        when(cache.getCount("mm:auth:login-fail:alice")).thenReturn(2L);

        assertDoesNotThrow(() -> limiter.assertAllowed("alice"));
    }

    @Test
    void assertAllowed_reachedThreshold_throws429() {
        when(cache.getCount("mm:auth:login-fail:alice")).thenReturn(3L);

        BusinessException e = assertThrows(BusinessException.class, () -> limiter.assertAllowed("alice"));

        assertEquals(429, e.getHttpStatus());
        assertEquals(429, e.getCode());
        assertEquals("登录失败次数过多，请 15 分钟后再试", e.getMessage());
    }

    @Test
    void recordFailure_incrementsWithWindow() {
        limiter.recordFailure("alice");

        verify(cache).increment("mm:auth:login-fail:alice", Duration.ofMinutes(15));
    }

    @Test
    void recordFailure_normalizesUsername() {
        limiter.recordFailure("  Alice ");

        // 与注册/登录一致，否则 Alice 与 alice 会各算一份，等于把阈值翻倍
        verify(cache).increment("mm:auth:login-fail:alice", Duration.ofMinutes(15));
    }

    @Test
    void reset_evictsCounter() {
        limiter.reset("alice");

        verify(cache).evict("mm:auth:login-fail:alice");
    }

    @Test
    void disabledCache_alwaysAllows() {
        when(cache.isEnabled()).thenReturn(false);

        assertDoesNotThrow(() -> limiter.assertAllowed("alice"));
        limiter.recordFailure("alice");

        verify(cache, never()).increment(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any());
    }

    @Test
    void blankUsername_isNoop() {
        limiter.recordFailure("  ");
        limiter.assertAllowed(" ");

        verify(cache, never()).increment(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any());
    }
}
