package com.example.miniaagent.auth;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 认证拦截范围
 * <p>
 * 只拦 {@code /api/**}，白名单是「登录前必须能访问」的三个入口。
 * 注意这里没有放行 swagger：它不在 {@code /api} 下，本来就拦不到。
 */
@Configuration
@RequiredArgsConstructor
public class AuthWebConfig implements WebMvcConfigurer {

    private final AuthInterceptor authInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(authInterceptor)
                .addPathPatterns("/api/**")
                .excludePathPatterns(
                        // 登录与注册本身不可能带令牌
                        "/api/auth/login",
                        "/api/auth/register",
                        // 健康检查用于探活，鉴权会让负载均衡误判服务不可用
                        "/api/runtime/health"
                );
    }
}
