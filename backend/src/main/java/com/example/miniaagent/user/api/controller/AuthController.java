package com.example.miniaagent.user.api.controller;

import com.example.miniaagent.auth.JwtService;
import com.example.miniaagent.auth.UserContext;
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
     *
     * @param request 登录请求
     * @return 令牌与用户信息
     */
    @PostMapping("/login")
    public R<LoginVO> login(@Valid @RequestBody LoginRequest request) {
        User user = userService.authenticate(request.getUsername(), request.getPassword());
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
     * JWT 是无状态的，服务端没有「作废」这个动作，真正的退出是前端丢弃令牌。
     * 保留这个接口是为了让前端有一个语义明确的调用点，而不是「退出时什么都不做」。
     * 若将来需要强制下线，得引入令牌黑名单（Redis + jti），那是另一套成本。
     *
     * @return 成功
     */
    @PostMapping("/logout")
    public R<Void> logout() {
        return R.success();
    }

    /**
     * 构造登录返回
     *
     * @param user 用户
     * @return 令牌 + 用户
     */
    private LoginVO issue(User user) {
        return LoginVO.builder()
                .token(jwtService.issue(user))
                .tokenType("Bearer")
                .expiresAt(jwtService.expiresAtMillis())
                .user(UserVO.from(user))
                .build();
    }
}
