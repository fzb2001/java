package com.example.miniaagent.auth;

import com.example.miniaagent.common.exception.BusinessException;
import com.example.miniaagent.user.domain.User;
import com.example.miniaagent.user.domain.UserRole;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.UUID;

/**
 * JWT 签发与校验
 * <p>
 * 选 JWT 而不是 Session 的理由：本项目是前后端分离 + SSE，
 * 令牌放请求头既能穿过代理，也不需要为流式线程单独解决会话共享问题。
 * <p>
 * 不做刷新令牌：单令牌 + 7 天有效期对当前规模足够；
 * 做 refresh 就要处理「刷新时旧令牌是否作废」，那是另一套存储与状态机。
 */
@Slf4j
@Service
public class JwtService {

    private static final String CLAIM_USERNAME = "username";
    private static final String CLAIM_NICKNAME = "nickname";
    private static final String CLAIM_ROLE = "role";

    private final AuthProperties properties;
    private final SecretKey key;

    public JwtService(AuthProperties properties) {
        this.properties = properties;
        // 密钥长度已由 AuthProperties#validate 在启动时校验，这里不会抛 WeakKeyException
        this.key = Keys.hmacShaKeyFor(properties.getJwtSecret().getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 签发令牌
     *
     * @param user 用户
     * @return 紧凑格式的 JWT
     */
    public String issue(User user) {
        Instant now = Instant.now();
        Instant exp = now.plus(properties.getTokenTtlHours(), ChronoUnit.HOURS);
        return Jwts.builder()
                // jti 是「服务端退出」的唯一抓手：JWT 本身无状态，只能靠它做吊销标记
                .id(UUID.randomUUID().toString())
                .subject(String.valueOf(user.getId()))
                .claim(CLAIM_USERNAME, user.getUsername())
                .claim(CLAIM_NICKNAME, user.getNickname())
                .claim(CLAIM_ROLE, UserRole.of(user.getRole()).name())
                .issuedAt(Date.from(now))
                .expiration(Date.from(exp))
                .signWith(key)
                .compact();
    }

    /**
     * 令牌过期时间（毫秒时间戳），供前端提前续期或提示
     *
     * @return 过期时间戳
     */
    public long expiresAtMillis() {
        return Instant.now().plus(properties.getTokenTtlHours(), ChronoUnit.HOURS).toEpochMilli();
    }

    /**
     * 解析并校验令牌
     * <p>
     * 签名错误、格式非法、已过期全部统一为 401，不向客户端区分具体原因——
     * 区分「签名错」和「过期」对攻击者有价值（可探测令牌是否被正确签发），对用户没有。
     *
     * @param token 紧凑格式的 JWT
     * @return 身份
     * @throws BusinessException 401 令牌无效
     */
    public UserPrincipal parse(String token) {
        return verify(token).principal();
    }

    /**
     * 校验令牌并返回身份 + 令牌元数据
     * <p>
     * 拦截器需要 jti 去查吊销名单，退出接口需要过期时间去算黑名单 TTL，
     * 所以真正的解析逻辑放在这里，{@link #parse} 只是它的薄封装。
     *
     * @param token 紧凑格式的 JWT
     * @return 校验结果
     * @throws BusinessException 401 令牌无效
     */
    public VerifiedToken verify(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(key)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            Long userId = Long.valueOf(claims.getSubject());
            UserPrincipal principal = new UserPrincipal(
                    userId,
                    claims.get(CLAIM_USERNAME, String.class),
                    claims.get(CLAIM_NICKNAME, String.class),
                    UserRole.of(claims.get(CLAIM_ROLE, String.class)));
            return new VerifiedToken(principal, claims.getId(),
                    claims.getExpiration() == null ? Instant.now() : claims.getExpiration().toInstant());
        } catch (JwtException | IllegalArgumentException e) {
            log.debug("JWT 校验失败: {}", e.getMessage());
            throw new BusinessException(401, "登录已过期，请重新登录");
        }
    }
}
