package com.example.miniaagent.cache;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 缓存键约定
 * <p>
 * 所有键在这里生成，而不是各模块自己拼字符串。
 * 好处是「Redis 里到底有哪些键、分别属于谁」有唯一答案，
 * 排查脏数据时不需要全仓 grep。
 */
@Component
@RequiredArgsConstructor
public class CacheKeys {

    private final CacheProperties properties;

    /**
     * 会话最近消息列表
     *
     * @param conversationId 会话 ID
     * @return 键
     */
    public String conversationMessages(String conversationId) {
        return properties.getKeyPrefix() + ":conv:msgs:" + conversationId;
    }

    /**
     * Agent 元数据
     *
     * @param agentId Agent ID
     * @return 键
     */
    public String agent(Long agentId) {
        return properties.getKeyPrefix() + ":agent:" + agentId;
    }

    /**
     * 已吊销的令牌（按 jti）
     *
     * @param tokenId JWT 的 jti
     * @return 键
     */
    public String revokedToken(String tokenId) {
        return properties.getKeyPrefix() + ":auth:revoked:" + tokenId;
    }

    /**
     * 某账号当前有效的会话（值 = jti）
     *
     * @param userId 用户 ID
     * @return 键
     */
    public String session(Long userId) {
        return properties.getKeyPrefix() + ":auth:session:" + userId;
    }

    /**
     * 某账号的连续登录失败计数
     *
     * @param username 登录名（已归一化）
     * @return 键
     */
    public String loginFailure(String username) {
        return properties.getKeyPrefix() + ":auth:login-fail:" + username;
    }
}
