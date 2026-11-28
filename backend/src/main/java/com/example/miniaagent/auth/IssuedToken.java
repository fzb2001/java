package com.example.miniaagent.auth;

import java.time.Instant;

/**
 * 签发结果
 * <p>
 * 只返回字符串令牌是不够的：调用方还需要 jti 去登记「当前会话」、需要过期时间去算 TTL。
 * 让它们再解析一遍令牌既浪费又容易与签发逻辑漂移。
 *
 * @param token     紧凑格式的 JWT
 * @param tokenId   令牌 ID（jti）
 * @param expiresAt 过期时间
 */
public record IssuedToken(String token, String tokenId, Instant expiresAt) {
}
