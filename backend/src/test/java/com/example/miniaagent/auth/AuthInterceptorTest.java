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

/**
 * 认证拦截器
 * <p>
 * 保护的是「身份不可伪造」与「线程复用不串号」。
 */
class AuthInterceptorTest {

    private JwtService jwtService;
    private AuthInterceptor interceptor;

    @BeforeEach
    void setUp() {
        AuthProperties properties = new AuthProperties();
        properties.setJwtSecret("test-secret-0123456789-0123456789-abcdef");
        jwtService = new JwtService(properties);
        interceptor = new AuthInterceptor(jwtService);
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
        String token = jwtService.issue(user());

        boolean allowed = interceptor.preHandle(request("Bearer " + token), null, new Object());

        assertTrue(allowed);
        assertEquals(3L, UserContext.require().id());
        assertEquals("alice", UserContext.require().username());
    }

    @Test
    void afterCompletion_alwaysClearsIdentity() {
        interceptor.preHandle(request("Bearer " + jwtService.issue(user())), null, new Object());

        interceptor.afterCompletion(request(null), null, new Object(), null);

        assertNull(UserContext.current(), "线程复用下不清理身份会导致下一个请求越权");
    }

    @Test
    void optionsRequest_isAllowedWithoutToken() {
        MockHttpServletRequest preflight = request(null);
        preflight.setMethod("OPTIONS");

        assertTrue(interceptor.preHandle(preflight, null, new Object()));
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
