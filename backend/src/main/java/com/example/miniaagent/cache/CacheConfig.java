package com.example.miniaagent.cache;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * 缓存装配
 * <p>
 * 只需要注册配置类：{@code StringRedisTemplate} 由 Spring Boot 的 Redis 自动配置提供，
 * 这里不自定义序列化器——统一用「JSON 字符串 + 读取时指定类型」，
 * 比 JDK 序列化更可读，也避免反序列化漏洞。
 */
@Configuration
@EnableConfigurationProperties(CacheProperties.class)
public class CacheConfig {
}
