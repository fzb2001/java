package com.example.miniaagent.user.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 注册请求
 */
@Data
public class RegisterRequest {

    /**
     * 登录名：3-32 位字母、数字、下划线或短横线
     * <p>
     * 限制字符集不是洁癖：登录名会出现在日志、URL 与展示位，
     * 允许任意 Unicode 会带来同形字冒充（аdmin 里的 а 是西里尔字母）这类问题。
     */
    @NotBlank(message = "用户名不能为空")
    @Pattern(regexp = "^[a-zA-Z0-9_-]{3,32}$", message = "用户名需为 3-32 位字母、数字、下划线或短横线")
    private String username;

    /**
     * 密码：6-64 位
     * <p>
     * 不强制大小写数字组合——那类规则对真实强度贡献很小，
     * 却会把用户推向 Passw0rd! 这种可预测的形态；长度是更有效的约束。
     */
    @NotBlank(message = "密码不能为空")
    @Size(min = 6, max = 64, message = "密码长度需为 6-64 位")
    private String password;

    /**
     * 显示名，可空；为空时使用登录名
     */
    @Size(max = 50, message = "昵称最长 50 个字符")
    private String nickname;
}
