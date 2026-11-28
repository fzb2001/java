package com.example.miniaagent.cache;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Redis 缓存门面
 * <p>
 * 统一处理三件事：JSON 序列化、TTL、**失败降级**。
 * <p>
 * 降级的取舍：Redis 不可用时读取一律当作「未命中」回源数据库，写入静默丢弃。
 * 这样缓存层永远不会把主链路打挂——代价是这段时间内令牌吊销与登录限流失效
 * （见 {@link #exists} 的说明），这是可接受且必须写进文档的取舍。
 * <p>
 * 不做「本地 Map 兜底」：多实例下本地缓存无法与失效广播配合，
 * 会用「看起来生效了但别人读到的还是旧值」掩盖问题，比直接降级更危险。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RedisCache {

    /**
     * 故障日志的最小间隔：Redis 挂掉时每个请求都会失败，不限流会把日志写爆
     */
    private static final long WARN_INTERVAL_MS = 30_000L;

    private static final AtomicLong LAST_WARN_AT = new AtomicLong(0);

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final CacheProperties properties;

    /**
     * 读缓存
     *
     * @param key  键
     * @param type 目标类型（必须带泛型信息，否则 List 会被反序列化成 LinkedHashMap）
     * @param <T>  类型
     * @return 命中返回值；未命中、未启用、Redis 异常、脏数据均返回 empty
     */
    public <T> Optional<T> get(String key, TypeReference<T> type) {
        if (!properties.isEnabled()) {
            return Optional.empty();
        }
        try {
            String json = redis.opsForValue().get(key);
            if (json == null) {
                return Optional.empty();
            }
            return Optional.ofNullable(objectMapper.readValue(json, type));
        } catch (DataAccessException e) {
            warnUnavailable("读取", key, e);
            return Optional.empty();
        } catch (JsonProcessingException e) {
            // 脏数据（例如手工改过键值）不该让读请求一直失败：删掉，下次回源重建
            log.warn("缓存反序列化失败，已删除该键: key={}, error={}", key, e.getOriginalMessage());
            evict(key);
            return Optional.empty();
        }
    }

    /**
     * 写入裸字符串
     * <p>
     * 用于令牌 jti、会话标记这类「值本身就是标识符」的场景：
     * 走 JSON 会被写成 {@code "jti"}（带引号），在 redis-cli 里看一眼会以为值有问题，
     * 而且读取时要多一次 JSON 解析，没必要。
     *
     * @param key   键
     * @param value 原始字符串
     * @param ttl   过期时间
     */
    public void putRaw(String key, String value, Duration ttl) {
        if (!properties.isEnabled() || value == null) {
            return;
        }
        try {
            redis.opsForValue().set(key, value, ttl);
        } catch (DataAccessException e) {
            warnUnavailable("写入", key, e);
        }
    }

    /**
     * 读取裸字符串
     *
     * @param key 键
     * @return 值；不存在、未启用或异常返回 empty
     */
    public Optional<String> getRaw(String key) {
        if (!properties.isEnabled()) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(redis.opsForValue().get(key));
        } catch (DataAccessException e) {
            warnUnavailable("读取", key, e);
            return Optional.empty();
        }
    }

    /**
     * 写缓存
     *
     * @param key   键
     * @param value 值（会被序列化成 JSON）
     * @param ttl   过期时间
     */
    public void put(String key, Object value, Duration ttl) {
        if (!properties.isEnabled()) {
            return;
        }
        try {
            redis.opsForValue().set(key, objectMapper.writeValueAsString(value), ttl);
        } catch (JsonProcessingException e) {
            log.warn("缓存序列化失败，跳过写入: key={}, error={}", key, e.getOriginalMessage());
        } catch (DataAccessException e) {
            warnUnavailable("写入", key, e);
        }
    }

    /**
     * 删除缓存
     *
     * @param key 键
     */
    public void evict(String key) {
        if (!properties.isEnabled()) {
            return;
        }
        try {
            redis.delete(key);
        } catch (DataAccessException e) {
            warnUnavailable("删除", key, e);
        }
    }

    /**
     * 键是否存在
     * <p>
     * <b>失败时返回 false</b>，也就是令牌吊销检查在 Redis 不可用时放行。
     * 反过来（失败时当作已吊销）会让 Redis 一挂全站无法登录，
     * 而「吊销暂时失效」的影响面只限于「刚退出的令牌还能用到过期」。
     *
     * @param key 键
     * @return 存在返回 true；未启用或异常返回 false
     */
    public boolean exists(String key) {
        if (!properties.isEnabled()) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(redis.hasKey(key));
        } catch (DataAccessException e) {
            warnUnavailable("检查", key, e);
            return false;
        }
    }

    /**
     * 自增计数（首次写入时设置 TTL）
     *
     * @param key 键
     * @param ttl 过期时间，只在计数从 0 变 1 时设置
     * @return 自增后的值；Redis 不可用返回 -1
     */
    public long increment(String key, Duration ttl) {
        if (!properties.isEnabled()) {
            return -1L;
        }
        try {
            Long value = redis.opsForValue().increment(key);
            if (value != null && value == 1L) {
                redis.expire(key, ttl);
            }
            return value == null ? -1L : value;
        } catch (DataAccessException e) {
            warnUnavailable("自增", key, e);
            return -1L;
        }
    }

    /**
     * 读取计数
     *
     * @param key 键
     * @return 计数；不存在或异常返回 0
     */
    public long getCount(String key) {
        if (!properties.isEnabled()) {
            return 0L;
        }
        try {
            String raw = redis.opsForValue().get(key);
            return raw == null ? 0L : Long.parseLong(raw);
        } catch (DataAccessException e) {
            warnUnavailable("读取计数", key, e);
            return 0L;
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    /**
     * 缓存是否启用
     *
     * @return true 表示启用
     */
    public boolean isEnabled() {
        return properties.isEnabled();
    }

    /**
     * 故障日志限流：同类告警 30 秒内只打一次
     */
    private void warnUnavailable(String action, String key, Exception e) {
        long now = System.currentTimeMillis();
        long last = LAST_WARN_AT.get();
        if (now - last < WARN_INTERVAL_MS || !LAST_WARN_AT.compareAndSet(last, now)) {
            return;
        }
        log.warn("Redis 不可用，{} 已降级（本次仅记录一条，30 秒内不再重复）: key={}, error={}",
                action, key, e.getMessage());
    }
}
