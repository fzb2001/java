package com.example.miniaagent.auth;

import jakarta.annotation.PostConstruct;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;

/**
 * 认证配置（{@code app.auth.*}）
 * <p>
 * 密钥只从环境变量注入。dev 给了一个固定默认值是为了「重启后令牌仍然有效」，
 * 否则每次改代码都要重新登录，调试体验很差；这个默认值在日志里会被显式告警。
 */
@Slf4j
@Data
@ConfigurationProperties(prefix = "app.auth")
public class AuthProperties {

    /**
     * HS256 签名密钥，长度必须 ≥ 32 字节
     */
    private String jwtSecret;

    /**
     * 令牌有效期（小时）
     */
    private int tokenTtlHours = 168;

    /**
     * 是否在启动时确保管理员账号存在
     */
    private boolean bootstrapAdminEnabled = false;

    /**
     * 初始化管理员账号的登录名
     */
    private String bootstrapAdminUsername = "admin";

    /**
     * 初始化管理员账号的初始密码；仅在账号不存在时使用
     */
    private String bootstrapAdminPassword = "admin123";

    /**
     * 连续登录失败多少次后锁定
     */
    private int loginMaxAttempts = 5;

    /**
     * 登录失败计数的窗口，也是达到阈值后的锁定时长（分钟）
     */
    private int loginLockMinutes = 15;

    /**
     * 是否启用单账号单会话（新登录踢掉旧会话）
     * <p>
     * 关闭后同一账号可以在多台设备同时在线，只保留黑名单吊销能力。
     */
    private boolean singleSessionEnabled = true;

    /**
     * 启动校验
     * <p>
     * 密钥太短会让 HS256 的实际安全强度下降到一个可离线爆破的量级，
     * 这种事不能等出问题再发现，所以直接拒绝启动。
     */
    @PostConstruct
    public void validate() {
        if (!StringUtils.hasText(jwtSecret)) {
            throw new IllegalStateException(
                    "缺少 JWT 密钥：请设置环境变量 AUTH_JWT_SECRET（至少 32 个字符）");
        }
        int bytes = jwtSecret.getBytes(StandardCharsets.UTF_8).length;
        if (bytes < 32) {
            throw new IllegalStateException(
                    "JWT 密钥过短：当前 " + bytes + " 字节，HS256 要求至少 32 字节");
        }
        if (tokenTtlHours <= 0) {
            throw new IllegalStateException("app.auth.token-ttl-hours 必须大于 0");
        }
        if (bootstrapAdminEnabled && !StringUtils.hasText(bootstrapAdminPassword)) {
            // 生产 profile 的默认值是空串：开启初始化却没给密码时宁可启动失败，
            // 也不要造出一个密码为空的账号
            throw new IllegalStateException(
                    "开启 app.auth.bootstrap-admin-enabled 时必须提供 bootstrap-admin-password");
        }
        if (loginMaxAttempts <= 0 || loginLockMinutes <= 0) {
            throw new IllegalStateException("登录限流参数必须大于 0");
        }
        if (jwtSecret.startsWith("dev-only")) {
            log.warn("当前使用开发用 JWT 密钥（app.auth.jwt-secret 默认值），生产环境必须设置 AUTH_JWT_SECRET");
        }
    }
}
