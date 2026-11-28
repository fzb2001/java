package com.example.miniaagent.auth;

import com.example.miniaagent.common.exception.BusinessException;
import com.example.miniaagent.common.exception.GlobalExceptionHandler;
import com.example.miniaagent.support.TestUsers;
import com.example.miniaagent.user.api.controller.AuthController;
import com.example.miniaagent.user.domain.User;
import com.example.miniaagent.user.service.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

import java.time.LocalDateTime;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 认证接口
 * <p>
 * 关注三件事：登录成功下发令牌、登录失败是 401 且不泄露账号是否存在、
 * 注册后不要求用户再登录一次。
 */
class AuthControllerTest {

    private UserService userService;
    private TokenBlacklist tokenBlacklist;
    private LoginAttemptLimiter loginAttemptLimiter;
    private SessionRegistry sessionRegistry;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        userService = mock(UserService.class);
        tokenBlacklist = mock(TokenBlacklist.class);
        loginAttemptLimiter = mock(LoginAttemptLimiter.class);
        sessionRegistry = mock(SessionRegistry.class);

        AuthProperties properties = new AuthProperties();
        properties.setJwtSecret("test-secret-0123456789-0123456789-abcdef");
        AuthController controller = new AuthController(userService, new JwtService(properties),
                tokenBlacklist, loginAttemptLimiter, sessionRegistry);

        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();

        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setValidator(validator)
                .build();
    }

    @AfterEach
    void tearDown() {
        TestUsers.logout();
    }

    @Test
    void login_success_returnsTokenAndUser() throws Exception {
        when(userService.authenticate("alice", "secret123")).thenReturn(user());

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"alice\",\"password\":\"secret123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.token").isNotEmpty())
                .andExpect(jsonPath("$.data.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.data.expiresAt").isNumber())
                .andExpect(jsonPath("$.data.user.username").value("alice"))
                .andExpect(jsonPath("$.data.user.passwordHash").doesNotExist());

        // 登录时间属于统计，应该记
        verify(userService).touchLastLogin(1L);
        // 单会话：每次签发都要把 jti 登记为当前会话，否则旧令牌不会被顶掉
        verify(sessionRegistry).register(eq(1L), any(com.example.miniaagent.auth.IssuedToken.class));
    }

    @Test
    void login_wrongCredentials_returns401() throws Exception {
        when(userService.authenticate(eq("alice"), anyString()))
                .thenThrow(new BusinessException(401, "用户名或密码错误"));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"alice\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401))
                .andExpect(jsonPath("$.msg").value("用户名或密码错误"));

        verify(loginAttemptLimiter).recordFailure("alice");
    }

    @Test
    void login_disabledAccount_doesNotCountAsCredentialFailure() throws Exception {
        when(userService.authenticate(eq("alice"), anyString()))
                .thenThrow(new BusinessException(403, "账号已停用，请联系管理员"));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"alice\",\"password\":\"secret123\"}"))
                .andExpect(status().isForbidden());

        // 403 不是「猜错密码」，计入限流会让停用账号永远看不到正确提示
        verify(loginAttemptLimiter, never()).recordFailure(anyString());
    }

    @Test
    void login_lockedOut_returns429BeforeTouchingDatabase() throws Exception {
        org.mockito.Mockito.doThrow(new BusinessException(429, "登录失败次数过多，请 15 分钟后再试"))
                .when(loginAttemptLimiter).assertAllowed("alice");

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"alice\",\"password\":\"secret123\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value(429));

        verify(userService, never()).authenticate(anyString(), anyString());
    }

    @Test
    void login_success_resetsFailureCounter() throws Exception {
        when(userService.authenticate("alice", "secret123")).thenReturn(user());

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"alice\",\"password\":\"secret123\"}"))
                .andExpect(status().isOk());

        verify(loginAttemptLimiter).reset("alice");
    }

    @Test
    void login_missingPassword_returns400() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"alice\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.msg").value("密码不能为空"));
    }

    @Test
    void register_success_returnsTokenImmediately() throws Exception {
        when(userService.register(eq("alice"), eq("secret123"), any())).thenReturn(user());

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"alice\",\"password\":\"secret123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.token").isNotEmpty())
                .andExpect(jsonPath("$.data.user.username").value("alice"));
    }

    @Test
    void register_invalidUsername_returns400() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"a\",\"password\":\"secret123\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.msg").value("用户名需为 3-32 位字母、数字、下划线或短横线"));
    }

    @Test
    void register_duplicateUsername_returns409() throws Exception {
        when(userService.register(anyString(), anyString(), any()))
                .thenThrow(new BusinessException(409, "用户名已被占用"));

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"alice\",\"password\":\"secret123\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409));
    }

    @Test
    void me_returnsCurrentUserFromDatabase() throws Exception {
        TestUsers.loginAsAlice();
        User alice = user();
        alice.setNickname("改过的昵称");
        when(userService.requireById(1L)).thenReturn(alice);

        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(1))
                // 昵称以数据库为准，而不是令牌里的旧快照
                .andExpect(jsonPath("$.data.nickname").value("改过的昵称"));
    }

    @Test
    void logout_revokesBearerToken() throws Exception {
        mockMvc.perform(post("/api/auth/logout")
                        .header("Authorization", "Bearer token-abc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        // 没有这一步，「退出」只是前端丢令牌，旧令牌能一直用到过期
        verify(tokenBlacklist).revoke("token-abc");
    }

    @Test
    void logout_withoutHeader_isNoop() throws Exception {
        mockMvc.perform(post("/api/auth/logout"))
                .andExpect(status().isOk());

        verify(tokenBlacklist, never()).revoke(anyString());
    }

    private User user() {
        User user = new User();
        user.setId(1L);
        user.setUsername("alice");
        user.setNickname("Alice");
        user.setRole("USER");
        user.setStatus(1);
        user.setCreateTime(LocalDateTime.of(2026, 11, 28, 10, 0, 0));
        return user;
    }
}
