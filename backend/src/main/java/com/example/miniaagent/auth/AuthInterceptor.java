package com.example.miniaagent.auth;

import com.example.miniaagent.common.exception.BusinessException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 认证拦截器
 * <p>
 * 只做三件事：取 {@code Authorization: Bearer <token>}、校验、把身份放进 {@link UserContext}。
 * 不做权限判断——「这个 Agent 是不是你的」属于业务语义，放在服务层才能复用到非 HTTP 入口。
 * <p>
 * 为什么用拦截器而不是 Filter：需要拿到 Spring MVC 的 HandlerExceptionResolver，
 * 才能让抛出的 401 走统一的 {@code R} 响应体；Filter 阶段抛异常会绕过 @RestControllerAdvice，
 * 前端会拿到容器默认的 HTML 错误页。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AuthInterceptor implements HandlerInterceptor {

    private static final String HEADER = "Authorization";
    private static final String PREFIX = "Bearer ";

    private final JwtService jwtService;
    private final TokenBlacklist tokenBlacklist;
    private final SessionRegistry sessionRegistry;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        // 线程复用下可能残留上一个请求的身份，先清掉再绑定
        UserContext.clear();

        // CORS 预检不带令牌，放行（真正的跨域响应头由 CorsFilter 负责）
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }

        String header = request.getHeader(HEADER);
        if (!StringUtils.hasText(header) || !header.startsWith(PREFIX)) {
            throw new BusinessException(401, "未登录，请先登录");
        }

        String token = header.substring(PREFIX.length()).trim();
        if (!StringUtils.hasText(token)) {
            throw new BusinessException(401, "未登录，请先登录");
        }

        VerifiedToken verified = jwtService.verify(token);
        // 吊销检查放在验签之后：签名都不对的令牌没必要查 Redis
        if (tokenBlacklist.isRevoked(verified.tokenId())) {
            throw new BusinessException(401, "登录已失效，请重新登录");
        }
        // 单账号单会话：这张令牌不是该账号最近一次登录签发的，说明已被顶掉
        if (!sessionRegistry.isCurrent(verified.principal().id(), verified.tokenId())) {
            throw new BusinessException(401, "账号已在其他设备登录，请重新登录");
        }

        UserContext.set(verified.principal());
        return true;
    }
    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        // 无论成功失败都必须清理：Tomcat 线程会被下一个请求复用
        UserContext.clear();
    }
}
