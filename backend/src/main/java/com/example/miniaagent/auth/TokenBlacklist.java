package com.example.miniaagent.auth;

import com.example.miniaagent.cache.CacheKeys;
import com.example.miniaagent.cache.RedisCache;
import com.example.miniaagent.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.Instant;

/**
 * 令牌吊销名单
 * <p>
 * JWT 是无状态的，服务端本来没有「退出」这个动作。要支持真正的退出，
 * 只能把「已作废的 jti」记下来，校验时查一次。
 * <p>
 * 存 Redis 而不是内存：多实例部署时，用户在 A 实例退出，B 实例也必须认账。
 * <p>
 * TTL 等于令牌剩余有效期——过期之后令牌本身就无效了，黑名单再留着只是占内存。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TokenBlacklist {

    private final RedisCache cache;
    private final CacheKeys keys;
    private final JwtService jwtService;

    /**
     * 吊销一个令牌
     * <p>
     * 令牌本身已过期 / 签名非法时直接忽略：它已经不能用了，没有吊销的必要。
     *
     * @param rawToken 原始 JWT（不含 Bearer 前缀）
     */
    public void revoke(String rawToken) {
        if (!StringUtils.hasText(rawToken)) {
            return;
        }
        try {
            VerifiedToken verified = jwtService.verify(rawToken);
            if (!StringUtils.hasText(verified.tokenId())) {
                // 本次改造之前签发的令牌没有 jti，无法精确吊销；等它自然过期
                log.debug("令牌缺少 jti，跳过吊销: userId={}", verified.principal().id());
                return;
            }

            long remainingSeconds = Duration.between(Instant.now(), verified.expiresAt()).getSeconds();
            if (remainingSeconds <= 0) {
                return;
            }

            cache.putRaw(keys.revokedToken(verified.tokenId()), "1", Duration.ofSeconds(remainingSeconds));
            log.info("令牌已吊销: userId={}, jti={}, 剩余 {} 秒",
                    verified.principal().id(), verified.tokenId(), remainingSeconds);
        } catch (BusinessException e) {
            log.debug("退出登录时令牌已失效，无需吊销: {}", e.getMessage());
        }
    }

    /**
     * 令牌是否已被吊销
     *
     * @param tokenId JWT 的 jti
     * @return true 表示已吊销
     */
    public boolean isRevoked(String tokenId) {
        return StringUtils.hasText(tokenId) && cache.exists(keys.revokedToken(tokenId));
    }
}
