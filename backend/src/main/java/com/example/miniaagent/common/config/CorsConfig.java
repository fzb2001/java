package com.example.miniaagent.common.config;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

import java.util.Arrays;
import java.util.List;

/**
 * CORS 跨域配置类
 * <p>
 * 允许来源由配置项 {@code app.cors.allowed-origins} 决定：
 * - dev profile：{@code *}，方便本地前后端分离调试
 * - prod profile：由环境变量 {@code CORS_ALLOWED_ORIGINS} 提供逗号分隔白名单，
 *   未配置时不放行任何跨域来源（仅允许同源访问），避免"通配符 + 携带凭证"的安全隐患。
 */
@Slf4j
@Configuration
public class CorsConfig {

    /**
     * 允许的来源，支持逗号分隔多个；{@code *} 表示通配
     */
    @Value("${app.cors.allowed-origins:*}")
    private String allowedOrigins;

    /**
     * 是否允许携带凭证（Cookie 等）
     */
    @Value("${app.cors.allow-credentials:true}")
    private boolean allowCredentials;

    @PostConstruct
    public void checkConfig() {
        if (origins().isEmpty()) {
            log.warn("CORS 未配置允许来源（app.cors.allowed-origins），将仅允许同源访问");
        }
    }

    /**
     * 创建 CORS 过滤器
     *
     * @return CorsFilter 实例
     */
    @Bean
    public CorsFilter corsFilter() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOriginPatterns(origins());
        config.addAllowedHeader("*");
        config.addAllowedMethod("*");
        config.setAllowCredentials(allowCredentials);
        // 预检请求缓存时间（秒）
        config.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return new CorsFilter(source);
    }

    private List<String> origins() {
        return Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(origin -> !origin.isEmpty())
                .toList();
    }
}
