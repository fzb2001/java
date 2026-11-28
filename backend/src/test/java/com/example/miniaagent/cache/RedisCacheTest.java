package com.example.miniaagent.cache;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * RedisCache
 * <p>
 * 重点不是「能存能取」，而是**Redis 挂掉时不能把业务打挂**：
 * 读返回未命中、写静默丢弃、计数返回 -1、存在性返回 false。
 */
class RedisCacheTest {

    private StringRedisTemplate redis;
    private ValueOperations<String, String> ops;
    private CacheProperties properties;
    private RedisCache cache;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        redis = mock(StringRedisTemplate.class);
        ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);

        properties = new CacheProperties();
        properties.setEnabled(true);
        ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
        cache = new RedisCache(redis, objectMapper, properties);
    }

    @Test
    void get_missingKey_returnsEmpty() {
        when(ops.get("k")).thenReturn(null);

        assertTrue(cache.get("k", new TypeReference<List<String>>() {
        }).isEmpty());
    }

    @Test
    void get_parsesJsonWithGenerics() {
        when(ops.get("k")).thenReturn("[\"a\",\"b\"]");

        Optional<List<String>> value = cache.get("k", new TypeReference<List<String>>() {
        });

        assertEquals(List.of("a", "b"), value.orElseThrow());
    }

    @Test
    void get_redisDown_returnsEmptyInsteadOfThrowing() {
        when(ops.get("k")).thenThrow(new RedisConnectionFailureException("connection refused"));

        assertTrue(cache.get("k", new TypeReference<String>() {
        }).isEmpty());
    }

    @Test
    void get_corruptedJson_evictsKeyAndReturnsEmpty() {
        when(ops.get("k")).thenReturn("{not-json");

        assertTrue(cache.get("k", new TypeReference<String>() {
        }).isEmpty());
        verify(redis).delete("k");
    }

    @Test
    void put_redisDown_doesNotThrow() {
        org.mockito.Mockito.doThrow(new RedisConnectionFailureException("down"))
                .when(ops).set(eq("k"), anyString(), any(Duration.class));

        assertDoesNotThrow(() -> cache.put("k", "v", Duration.ofMinutes(1)));
    }

    @Test
    void put_writesJsonWithTtl() {
        cache.put("k", List.of("x"), Duration.ofMinutes(5));

        verify(ops).set(eq("k"), eq("[\"x\"]"), eq(Duration.ofMinutes(5)));
    }

    @Test
    void exists_redisDown_returnsFalseFailOpen() {
        when(redis.hasKey("k")).thenThrow(new RedisConnectionFailureException("down"));

        // 返回 false = 当作「未吊销」，宁可暂时放宽也不把全站锁死
        assertFalse(cache.exists("k"));
    }

    @Test
    void increment_redisDown_returnsMinusOne() {
        when(ops.increment("k")).thenThrow(new RedisConnectionFailureException("down"));

        assertEquals(-1L, cache.increment("k", Duration.ofMinutes(15)));
    }

    @Test
    void increment_firstWrite_setsExpire() {
        when(ops.increment("k")).thenReturn(1L);

        assertEquals(1L, cache.increment("k", Duration.ofMinutes(15)));
        verify(redis).expire("k", Duration.ofMinutes(15));
    }

    @Test
    void increment_existingCounter_doesNotResetExpire() {
        when(ops.increment("k")).thenReturn(3L);

        cache.increment("k", Duration.ofMinutes(15));

        verify(redis, never()).expire(eq("k"), any(Duration.class));
    }

    @Test
    void getCount_unparsableValue_returnsZero() {
        when(ops.get("k")).thenReturn("abc");

        assertEquals(0L, cache.getCount("k"));
    }

    @Test
    void putRaw_storesPlainStringWithoutJsonQuotes() {
        cache.putRaw("k", "jti-1", Duration.ofMinutes(5));

        // 运维在 redis-cli 里应当看到 0429d9d2-… 而不是 "0429d9d2-…"
        verify(ops).set("k", "jti-1", Duration.ofMinutes(5));
    }

    @Test
    void getRaw_returnsValueAsIs() {
        when(ops.get("k")).thenReturn("jti-1");

        assertEquals("jti-1", cache.getRaw("k").orElseThrow());
    }

    @Test
    void getRaw_redisDown_returnsEmpty() {
        when(ops.get("k")).thenThrow(new RedisConnectionFailureException("down"));

        assertTrue(cache.getRaw("k").isEmpty());
    }

    @Test
    void disabled_shortCircuitsWithoutTouchingRedis() {
        properties.setEnabled(false);

        assertTrue(cache.get("k", new TypeReference<String>() {
        }).isEmpty());
        cache.put("k", "v", Duration.ofMinutes(1));
        cache.evict("k");
        assertFalse(cache.exists("k"));
        assertEquals(-1L, cache.increment("k", Duration.ofMinutes(1)));
        assertEquals(0L, cache.getCount("k"));

        verifyNoInteractions(redis);
    }
}
