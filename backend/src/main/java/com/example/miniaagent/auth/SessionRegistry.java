package com.example.miniaagent.auth;

import com.example.miniaagent.cache.CacheKeys;
import com.example.miniaagent.cache.RedisCache;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.Instant;

/**
 * 单账号单会话
 * <p>
 * 每个账号在 Redis 里只保留一个「当前 jti」。登录时覆盖写入，
 * 校验时比对令牌的 jti 与记录是否一致——不一致说明这个账号在别处登录过，
 * 当前这张令牌已经作废。
 * <p>
 * 与 {@link TokenBlacklist} 的分工：
 * <ul>
 *   <li>黑名单是「这张令牌主动退出」，精确到单个令牌</li>
 *   <li>会话记录是「这个账号现在只有一张令牌有效」，天然覆盖所有旧令牌</li>
 * </ul>
 * 两者都在拦截器里检查，命中任意一个都返回 401。
 * <p>
 * 为什么不清空旧记录、只覆盖：旧令牌的 jti 与新的不一致，比对时自然失败，
 * 不需要把每一个被顶掉的 jti 都写进黑名单（那需要知道每个旧令牌的剩余有效期）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SessionRegistry {

    private final RedisCache cache;
    private final CacheKeys keys;
    private final AuthProperties properties;

    /**
     * 登记当前会话（登录 / 注册成功后调用）
     * <p>
     * 直接覆盖同账号的旧值，旧令牌在下一次请求时因 jti 不匹配被拒。
     *
     * @param userId 用户 ID
     * @param token  刚签发的令牌
     */
    public void register(Long userId, IssuedToken token) {
        if (!enabled() || userId == null || token == null) {
            return;
        }
        long ttlSeconds = Duration.between(Instant.now(), token.expiresAt()).getSeconds();
        if (ttlSeconds <= 0) {
            return;
        }
        cache.putRaw(keys.session(userId), token.tokenId(), Duration.ofSeconds(ttlSeconds));
        log.debug("登记当前会话: userId={}, jti={}", userId, token.tokenId());
    }

    /**
     * 判断令牌是否为该账号当前有效的会话
     * <p>
     * 没有记录时返回 true（放行）：
     * Redis 故障、键过期、Redis 重启丢数据都会走到这里。
     * 如果在这里返回 false，Redis 一次抖动就会让所有在线用户被踢下线。
     *
     * @param userId  用户 ID
     * @param tokenId 令牌 jti
     * @return true 表示是当前会话
     */
    public boolean isCurrent(Long userId, String tokenId) {
        if (!enabled() || userId == null) {
            return true;
        }
        if (!StringUtils.hasText(tokenId)) {
            // 本次改造之前签发的令牌没有 jti，无法参与比对，交给过期兜底
            return true;
        }
        return cache.getRaw(keys.session(userId))
                .map(current -> current.equals(tokenId))
                .orElse(true);
    }

    /**
     * 功能是否生效：需要同时开启单会话开关与缓存
     */
    private boolean enabled() {
        return properties.isSingleSessionEnabled() && cache.isEnabled();
    }
}
