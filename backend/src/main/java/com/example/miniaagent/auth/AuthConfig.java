package com.example.miniaagent.auth;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * 认证相关装配
 * <p>
 * 只引入 {@code spring-security-crypto} 而不是整个 starter-security，
 * 是为了拿 BCrypt 而不引入它默认的过滤链（那会拦掉 swagger、改变错误响应格式，
 * 还会自动生成一个随机密码的 user 账号）。
 */
@Configuration
@EnableConfigurationProperties(AuthProperties.class)
public class AuthConfig {

    /**
     * 密码编码器
     * <p>
     * BCrypt 自带随机盐，同一密码两次哈希结果不同，因此校验只能走 {@code matches}，
     * 不能拿哈希做等值比较（这是最容易写错的一处）。
     *
     * @return BCrypt 编码器，强度 10（约 60-100ms/次，能拖慢离线爆破又不至于让登录变卡）
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(10);
    }
}
