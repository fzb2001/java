package com.example.miniaagent.user.api.controller;

import com.example.miniaagent.auth.IssuedToken;
import com.example.miniaagent.auth.JwtService;
import com.example.miniaagent.auth.LoginAttemptLimiter;
import com.example.miniaagent.auth.SessionRegistry;
import com.example.miniaagent.auth.TokenBlacklist;
import com.example.miniaagent.auth.UserContext;
import com.example.miniaagent.common.exception.BusinessException;
import com.example.miniaagent.common.response.R;
import com.example.miniaagent.user.api.dto.LoginRequest;
import com.example.miniaagent.user.api.dto.RegisterRequest;
import com.example.miniaagent.user.api.vo.LoginVO;
import com.example.miniaagent.user.api.vo.UserVO;
import com.example.miniaagent.user.domain.User;
import com.example.miniaagent.user.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 认证接口
 * <p>
 * 除 {@code /me} 与 {@code /logout} 外都在拦截器白名单里——
 * 登录前不可能带令牌，把它们也拦掉会导致「永远无法登录」。
 */
@Slf4j
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final UserService userService;
    private final JwtService jwtService;
    private final TokenBlacklist tokenBlacklist;
    private final LoginAttemptLimiter loginAttemptLimiter;
    private final SessionRegistry sessionRegistry;

    /**
     * 注册并直接登录
     *
     * @param request 注册请求
     * @return 令牌与用户信息
     */
    @PostMapping("/register")
    public R<LoginVO> register(@Valid @RequestBody RegisterRequest request) {
        User user = userService.register(request.getUsername(), request.getPassword(), request.getNickname());
        return R.success(issue(user));
    }

    /**
     * 登录
     * <p>
     * 失败次数按「用户名」在 Redis 里累计，达到阈值直接 429。
     * 只有凭证错误（401）计数，账号停用（403）不计数。
     *
     * @param request 登录请求
     * @return 令牌与用户信息
     */
    @PostMapping("/login")
    public R<LoginVO> login(@Valid @RequestBody LoginRequest request) {
        loginAttemptLimiter.assertAllowed(request.getUsername());

        User user;
        try {
            user = userService.authenticate(request.getUsername(), request.getPassword());
        } catch (BusinessException e) {
            if (e.getHttpStatus() != null && e.getHttpStatus() == 401) {
                loginAttemptLimiter.recordFailure(request.getUsername());
            }
            throw e;
        }

        // 成功即清零：避免「白天输错两次、晚上再错三次」被累积锁死
        loginAttemptLimiter.reset(request.getUsername());
        userService.touchLastLogin(user.getId());
        user.setLastLoginTime(java.time.LocalDateTime.now());
        return R.success(issue(user));
    }

    /**
     * 当前登录用户
     * <p>
     * 从数据库读而不是从令牌解：昵称、角色可能已经变了，
     * 令牌里的快照只用于「这张令牌是谁的」，不用于展示最新资料。
     *
     * @return 用户信息
     */
    @GetMapping("/me")
    public R<UserVO> me() {
        return R.success(UserVO.from(userService.requireById(UserContext.require().id())));
    }

    /**
     * 退出登录
     * <p>
     * 现在会真正吊销当前令牌：把 jti 写进 Redis 黑名单，TTL 等于令牌剩余有效期。
     * 之后用这张令牌再请求，拦截器会返回 401。
     * <p>
     * 前端即使不调这个接口、只丢弃令牌，也不影响安全性（令牌本身会过期），
     * 但调了之后「退出」才真正等于「这张令牌立即失效」。
     *
     * @param authorization 请求头，用于取出待吊销的令牌
     * @return 成功
     */
    @PostMapping("/logout")
    public R<Void> logout(@RequestHeader(value = "Authorization", required = false) String authorization) {
        if (authorization != null && authorization.startsWith("Bearer ")) {
            tokenBlacklist.revoke(authorization.substring("Bearer ".length()).trim());
        }
        return R.success();
    }

    /**
     * 构造登录返回
     * <p>
     * 签发即登记：把 jti 写成该账号的「当前会话」，旧的 jti 自然失效。
     * 注册走的也是这里，所以「注册后自动登录」同样遵守单会话。
     *
     * @param user 用户
     * @return 令牌 + 用户
     */
    private LoginVO issue(User user) {
        IssuedToken issued = jwtService.issue(user);
        sessionRegistry.register(user.getId(), issued);
        return LoginVO.builder()
                .token(issued.token())
                .tokenType("Bearer")
                .expiresAt(issued.expiresAt().toEpochMilli())
                .user(UserVO.from(user))
                .build();
    }
}
