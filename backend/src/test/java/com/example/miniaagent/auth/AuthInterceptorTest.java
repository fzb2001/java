package com.example.miniaagent.auth;

import com.example.miniaagent.common.exception.BusinessException;
import com.example.miniaagent.user.domain.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 认证拦截器
 * <p>
 * 保护的是「身份不可伪造」与「线程复用不串号」。
 */
class AuthInterceptorTest {

    private JwtService jwtService;
    private TokenBlacklist tokenBlacklist;
    private SessionRegistry sessionRegistry;
    private AuthInterceptor interceptor;

    @BeforeEach
    void setUp() {
        AuthProperties properties = new AuthProperties();
        properties.setJwtSecret("test-secret-0123456789-0123456789-abcdef");
        jwtService = new JwtService(properties);
        tokenBlacklist = mock(TokenBlacklist.class);
        sessionRegistry = mock(SessionRegistry.class);
        // 默认会话有效；被顶掉的用例单独覆盖
        when(sessionRegistry.isCurrent(any(), any())).thenReturn(true);
        interceptor = new AuthInterceptor(jwtService, tokenBlacklist, sessionRegistry);
        UserContext.clear();
    }

    @Test
    void missingHeader_throws401() {
        BusinessException e = assertThrows(BusinessException.class,
                () -> interceptor.preHandle(request(null), null, new Object()));

        assertEquals(401, e.getHttpStatus());
        assertNull(UserContext.current());
    }

    @Test
    void nonBearerScheme_throws401() {
        BusinessException e = assertThrows(BusinessException.class,
                () -> interceptor.preHandle(request("Basic abc"), null, new Object()));

        assertEquals(401, e.getHttpStatus());
    }

    @Test
    void validToken_bindsPrincipal() {
        String token = jwtService.issue(user()).token();

        boolean allowed = interceptor.preHandle(request("Bearer " + token), null, new Object());

        assertTrue(allowed);
        assertEquals(3L, UserContext.require().id());
        assertEquals("alice", UserContext.require().username());
    }

    @Test
    void afterCompletion_alwaysClearsIdentity() {
        interceptor.preHandle(request("Bearer " + jwtService.issue(user()).token()), null, new Object());

        interceptor.afterCompletion(request(null), null, new Object(), null);

        assertNull(UserContext.current(), "线程复用下不清理身份会导致下一个请求越权");
    }

    @Test
    void optionsRequest_isAllowedWithoutToken() {
        MockHttpServletRequest preflight = request(null);
        preflight.setMethod("OPTIONS");

        assertTrue(interceptor.preHandle(preflight, null, new Object()));
    }

    @Test
    void supersededToken_isRejectedWithOtherDeviceMessage() {
        String token = jwtService.issue(user()).token();
        when(sessionRegistry.isCurrent(any(), any())).thenReturn(false);

        BusinessException e = assertThrows(BusinessException.class,
                () -> interceptor.preHandle(request("Bearer " + token), null, new Object()));

        assertEquals(401, e.getHttpStatus());
        assertEquals("账号已在其他设备登录，请重新登录", e.getMessage());
        assertNull(UserContext.current());
    }

    @Test
    void revokedToken_isRejected() {
        String token = jwtService.issue(user()).token();
        when(tokenBlacklist.isRevoked(any())).thenReturn(true);

        BusinessException e = assertThrows(BusinessException.class,
                () -> interceptor.preHandle(request("Bearer " + token), null, new Object()));

        assertEquals(401, e.getHttpStatus());
        assertEquals("登录已失效，请重新登录", e.getMessage());
        assertNull(UserContext.current(), "被拒绝的令牌不能绑定身份");
    }

    private MockHttpServletRequest request(String authorization) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/agent");
        if (authorization != null) {
            request.addHeader("Authorization", authorization);
        }
        return request;
    }

    private User user() {
        User user = new User();
        user.setId(3L);
        user.setUsername("alice");
        user.setNickname("Alice");
        user.setRole("USER");
        return user;
    }
}
