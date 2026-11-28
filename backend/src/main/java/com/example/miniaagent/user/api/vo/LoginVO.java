package com.example.miniaagent.user.api.vo;

import lombok.Builder;
import lombok.Data;

/**
 * 登录 / 注册成功后的返回
 * <p>
 * 注册直接返回令牌而不是「请去登录」：少一次往返，
 * 也避免「注册成功但密码记错立刻登不进去」的尴尬。
 */
@Data
@Builder
public class LoginVO {

    /**
     * JWT
     */
    private String token;

    /**
     * 固定 Bearer，方便前端直接拼 Authorization 头
     */
    private String tokenType;

    /**
     * 过期时间（毫秒时间戳）
     */
    private Long expiresAt;

    /**
     * 当前用户
     */
    private UserVO user;
}
