package com.example.miniaagent.auth;

import java.time.Instant;

/**
 * 校验通过的令牌
 * <p>
 * 之所以不把 {@code tokenId} / {@code expiresAt} 塞进 {@link UserPrincipal}：
 * 身份是业务要用的东西，令牌元数据是认证层要用的东西，混在一起会让
 * 「把 principal 传进 Service」时顺带传了一堆无意义的字段。
 *
 * @param principal 身份
 * @param tokenId   令牌 ID（JWT 的 jti），吊销时按它记录
 * @param expiresAt 过期时间
 */
public record VerifiedToken(UserPrincipal principal, String tokenId, Instant expiresAt) {
}
