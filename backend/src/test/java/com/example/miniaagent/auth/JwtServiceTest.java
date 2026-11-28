package com.example.miniaagent.auth;

import com.example.miniaagent.common.exception.BusinessException;
import com.example.miniaagent.user.domain.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * JWT 签发与校验
 * <p>
 * 这里保护的是「身份不可伪造」：签名被改、换了密钥、过期，三种情况都必须 401。
 */
class JwtServiceTest {

    private static final String SECRET = "test-secret-0123456789-0123456789-abcdef";

    private AuthProperties properties;
    private JwtService jwtService;

    @BeforeEach
    void setUp() {
        properties = new AuthProperties();
        properties.setJwtSecret(SECRET);
        properties.setTokenTtlHours(2);
        jwtService = new JwtService(properties);
    }

    @Test
    void issueThenParse_roundTripsIdentity() {
        User user = user(7L, "Alice", "ADMIN");

        UserPrincipal principal = jwtService.parse(jwtService.issue(user).token());

        assertEquals(7L, principal.id());
        assertEquals("alice", principal.username());
        assertEquals("Alice", principal.nickname());
        assertEquals("ADMIN", principal.role().name());
    }

    @Test
    void parse_tamperedToken_throws401() {
        String token = jwtService.issue(user(1L, "alice", "USER")).token();

        BusinessException e = assertThrows(BusinessException.class,
                () -> jwtService.parse(token + "x"));

        assertEquals(401, e.getHttpStatus());
        assertEquals("登录已过期，请重新登录", e.getMessage());
    }

    @Test
    void parse_tokenSignedByAnotherKey_throws401() {
        AuthProperties other = new AuthProperties();
        other.setJwtSecret("another-secret-0123456789-0123456789-zzzz");
        String foreignToken = new JwtService(other).issue(user(1L, "alice", "USER")).token();

        BusinessException e = assertThrows(BusinessException.class,
                () -> jwtService.parse(foreignToken));

        assertEquals(401, e.getHttpStatus(), "换密钥签出的令牌不能被接受");
    }

    @Test
    void parse_expiredToken_throws401() {
        properties.setTokenTtlHours(-1);
        JwtService expiredIssuer = new JwtService(properties);
        String expired = expiredIssuer.issue(user(1L, "alice", "USER")).token();

        BusinessException e = assertThrows(BusinessException.class, () -> jwtService.parse(expired));

        assertEquals(401, e.getHttpStatus());
    }

    @Test
    void issue_returnsTokenIdAndExpiryConsistentWithClaims() {
        IssuedToken issued = jwtService.issue(user(1L, "alice", "USER"));

        VerifiedToken verified = jwtService.verify(issued.token());

        assertEquals(issued.tokenId(), verified.tokenId(), "签发的 jti 必须与令牌里的一致，否则单会话比对会永远失败");
        assertTrue(issued.expiresAt().isAfter(java.time.Instant.now()));
        assertEquals(issued.expiresAt().getEpochSecond(), verified.expiresAt().getEpochSecond());
    }

    @Test
    void validate_rejectsShortSecret() {
        AuthProperties weak = new AuthProperties();
        weak.setJwtSecret("too-short");

        IllegalStateException e = assertThrows(IllegalStateException.class, weak::validate);

        assertTrue(e.getMessage().contains("过短"));
    }

    @Test
    void validate_rejectsBlankSecret() {
        AuthProperties blank = new AuthProperties();
        blank.setJwtSecret(" ");

        assertThrows(IllegalStateException.class, blank::validate);
    }

    @Test
    void validate_rejectsBootstrapWithoutPassword() {
        AuthProperties props = new AuthProperties();
        props.setJwtSecret(SECRET);
        props.setBootstrapAdminEnabled(true);
        props.setBootstrapAdminPassword("");

        assertThrows(IllegalStateException.class, props::validate,
                "开启初始化管理员却没给密码，宁可启动失败也不能造出空密码账号");
    }

    private User user(Long id, String nickname, String role) {
        User user = new User();
        user.setId(id);
        user.setUsername("alice");
        user.setNickname(nickname);
        user.setRole(role);
        return user;
    }
}
