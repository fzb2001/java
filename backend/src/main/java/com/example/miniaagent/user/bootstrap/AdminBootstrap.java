package com.example.miniaagent.user.bootstrap;

import com.example.miniaagent.auth.AuthProperties;
import com.example.miniaagent.user.domain.User;
import com.example.miniaagent.user.domain.UserRole;
import com.example.miniaagent.user.domain.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 初始化管理员账号
 * <p>
 * 只在「表里还没有这个用户」时创建，重复启动不会覆盖已改过的密码——
 * 否则每次重启都会把管理员密码重置回默认值，等于留了一个公开后门。
 * <p>
 * dev 默认开启（方便第一次跑起来）；prod 默认关闭，需要显式设置
 * {@code AUTH_BOOTSTRAP_ADMIN=true} 且同时提供 {@code AUTH_BOOTSTRAP_ADMIN_PASSWORD}。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "app.auth", name = "bootstrap-admin-enabled", havingValue = "true")
public class AdminBootstrap implements ApplicationRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthProperties properties;

    @Override
    public void run(ApplicationArguments args) {
        String username = properties.getBootstrapAdminUsername();
        if (userRepository.findByUsername(username).isPresent()) {
            return;
        }

        LocalDateTime now = LocalDateTime.now();
        User admin = new User();
        admin.setUsername(username);
        admin.setPasswordHash(passwordEncoder.encode(properties.getBootstrapAdminPassword()));
        admin.setNickname("管理员");
        admin.setRole(UserRole.ADMIN.name());
        admin.setStatus(1);
        admin.setCreateTime(now);
        admin.setUpdateTime(now);
        userRepository.save(admin);

        log.warn("已创建初始管理员账号: {} / {}（请登录后立即修改密码）",
                username, properties.getBootstrapAdminPassword());
    }
}
