package com.example.miniaagent.user.service.impl;

import com.example.miniaagent.common.exception.BusinessException;
import com.example.miniaagent.user.domain.User;
import com.example.miniaagent.user.domain.UserRole;
import com.example.miniaagent.user.domain.repository.UserRepository;
import com.example.miniaagent.user.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;

/**
 * 用户服务实现
 * <p>
 * 两处刻意的设计：
 * <ul>
 *   <li>用户名重复不先说「用户名已存在」，而是先查一次、再靠唯一索引兜住并发——
 *       两者都要有，只查一次会有并发窗口，只靠索引会抛 500</li>
 *   <li>登录失败不区分「用户不存在」与「密码错误」，避免账号枚举</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserServiceImpl implements UserService {

    private static final String LOGIN_FAILED_MESSAGE = "用户名或密码错误";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    @Transactional
    public User register(String username, String rawPassword, String nickname) {
        String normalized = normalizeUsername(username);

        if (userRepository.findByUsername(normalized).isPresent()) {
            throw new BusinessException(409, "用户名已被占用");
        }

        LocalDateTime now = LocalDateTime.now();
        User user = new User();
        user.setUsername(normalized);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setNickname(StringUtils.hasText(nickname) ? nickname.trim() : normalized);
        // 注册入口只产生普通用户；管理员只能由初始化或后续后台操作产生
        user.setRole(UserRole.USER.name());
        user.setStatus(1);
        user.setCreateTime(now);
        user.setUpdateTime(now);

        try {
            User saved = userRepository.save(user);
            log.info("注册用户: id={}, username={}", saved.getId(), saved.getUsername());
            return saved;
        } catch (DuplicateKeyException e) {
            // 并发注册同名：唯一索引是最终裁判
            throw new BusinessException(409, "用户名已被占用");
        }
    }

    @Override
    public User authenticate(String username, String rawPassword) {
        User user = userRepository.findByUsername(username == null ? null : username.trim().toLowerCase())
                .orElse(null);

        if (user == null || !passwordEncoder.matches(rawPassword, user.getPasswordHash())) {
            // 用户不存在时也做一次哈希比较，让两条分支耗时接近，降低时序侧信道的信息量。
            // 这里是一个格式合法的 BCrypt 串（不是任何真实账号的密码），仅为消耗同等 CPU
            if (user == null) {
                passwordEncoder.matches(rawPassword, "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy");
            }
            throw new BusinessException(401, LOGIN_FAILED_MESSAGE);
        }

        if (!user.isEnabled()) {
            throw new BusinessException(403, "账号已停用，请联系管理员");
        }

        log.info("登录成功: id={}, username={}", user.getId(), user.getUsername());
        return user;
    }

    @Override
    public User requireById(Long id) {
        return userRepository.findById(id)
                // 令牌有效但账号已被删除：按未登录处理，前端会跳登录页
                .orElseThrow(() -> new BusinessException(401, "账号不存在，请重新登录"));
    }

    @Override
    public void touchLastLogin(Long userId) {
        try {
            User patch = new User();
            patch.setId(userId);
            patch.setLastLoginTime(LocalDateTime.now());
            userRepository.update(patch);
        } catch (Exception e) {
            // 统计字段写失败不影响登录本身
            log.warn("更新最近登录时间失败: userId={}", userId, e);
        }
    }

    @Override
    @Transactional
    public User updateNickname(Long userId, String nickname) {
        User patch = new User();
        patch.setId(userId);
        patch.setNickname(StringUtils.hasText(nickname) ? nickname.trim() : null);
        userRepository.update(patch);
        return requireById(userId);
    }

    @Override
    @Transactional
    public void changePassword(Long userId, String oldPassword, String newPassword) {
        User user = requireById(userId);

        if (!passwordEncoder.matches(oldPassword, user.getPasswordHash())) {
            throw new BusinessException(400, "原密码不正确");
        }
        if (passwordEncoder.matches(newPassword, user.getPasswordHash())) {
            throw new BusinessException(400, "新密码不能与原密码相同");
        }

        User patch = new User();
        patch.setId(userId);
        patch.setPasswordHash(passwordEncoder.encode(newPassword));
        userRepository.update(patch);
        log.info("修改密码成功: userId={}", userId);
    }

    /**
     * 登录名归一化：去空白并转小写
     * <p>
     * 数据库排序规则本身不区分大小写，这里再显式转一次，
     * 保证「Admin 注册后 admin 无法重复注册」在所有环境都成立。
     *
     * @param username 原始登录名
     * @return 归一化后的登录名
     */
    private String normalizeUsername(String username) {
        if (!StringUtils.hasText(username)) {
            throw new BusinessException(400, "用户名不能为空");
        }
        return username.trim().toLowerCase();
    }
}
