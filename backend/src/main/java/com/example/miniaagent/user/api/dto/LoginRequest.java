package com.example.miniaagent.user.api.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 登录请求
 */
@Data
public class LoginRequest {

    /**
     * 登录名
     */
    @NotBlank(message = "用户名不能为空")
    private String username;

    /**
     * 明文密码（只在 TLS 通道内传输，服务端不落库）
     */
    @NotBlank(message = "密码不能为空")
    private String password;
}
