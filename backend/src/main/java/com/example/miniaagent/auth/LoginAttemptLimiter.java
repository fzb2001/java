package com.example.miniaagent.auth;

import com.example.miniaagent.cache.CacheKeys;
import com.example.miniaagent.cache.RedisCache;
import com.example.miniaagent.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.Duration;

/**
 * 登录失败限流
 * <p>
 * 按账号计数，窗口内失败达到阈值就临时锁定。
 * 只统计「用户名或密码错误」（401），账号停用（403）不计入——
 * 否则管理员停用一个号，反而会让这个号永远登录不上而不是得到一个明确提示。
 * <p>
 * 已知局限：只按用户名计数，攻击者换账号名喷洒（credential stuffing）不受约束；
 * 按 IP 计数需要拿到真实客户端 IP（反代头可信性），当前部署形态下先不做。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LoginAttemptLimiter {

    private final RedisCache cache;
    private final CacheKeys keys;
    private final AuthProperties properties;

    /**
     * 检查是否已被锁定
     *
     * @param username 登录名
     * @throws BusinessException 429 失败次数过多
     */
    public void assertAllowed(String username) {
        if (!cache.isEnabled() || !StringUtils.hasText(username)) {
            return;
        }
        long failures = cache.getCount(key(username));
        if (failures >= properties.getLoginMaxAttempts()) {
            throw new BusinessException(429,
                    "登录失败次数过多，请 " + properties.getLoginLockMinutes() + " 分钟后再试");
        }
    }

    /**
     * 记录一次失败
     *
     * @param username 登录名
     */
    public void recordFailure(String username) {
        if (!cache.isEnabled() || !StringUtils.hasText(username)) {
            return;
        }
        long failures = cache.increment(key(username),
                Duration.ofMinutes(properties.getLoginLockMinutes()));
        if (failures == properties.getLoginMaxAttempts()) {
            log.warn("账号触发登录限流: username={}, 锁定 {} 分钟",
                    username, properties.getLoginLockMinutes());
        }
    }

    /**
     * 登录成功后清空计数
     *
     * @param username 登录名
     */
    public void reset(String username) {
        if (!cache.isEnabled() || !StringUtils.hasText(username)) {
            return;
        }
        cache.evict(key(username));
    }

    private String key(String username) {
        // 与注册/登录同一归一化规则，避免 Alice / alice 各算一份
        return keys.loginFailure(username.trim().toLowerCase());
    }
}
