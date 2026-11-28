package com.example.miniaagent.user.service;

import com.example.miniaagent.user.domain.User;

/**
 * 用户服务
 * <p>
 * 负责账号的创建、认证与资料维护。
 * 密码在这一层完成哈希与校验，Controller 永远拿不到也不应该拿到明文密码的落库形式。
 */
public interface UserService {

    /**
     * 注册普通用户
     *
     * @param username    登录名（已由 DTO 校验格式）
     * @param rawPassword 明文密码
     * @param nickname    显示名，可为空
     * @return 创建后的用户
     * @throws com.example.miniaagent.common.exception.BusinessException 409 用户名已存在
     */
    User register(String username, String rawPassword, String nickname);

    /**
     * 校验账号密码
     *
     * @param username    登录名
     * @param rawPassword 明文密码
     * @return 用户
     * @throws com.example.miniaagent.common.exception.BusinessException 401 用户名或密码错误；403 账号已停用
     */
    User authenticate(String username, String rawPassword);

    /**
     * 按 ID 查询
     *
     * @param id 用户 ID
     * @return 用户
     * @throws com.example.miniaagent.common.exception.BusinessException 401 用户不存在（令牌指向已删除账号）
     */
    User requireById(Long id);

    /**
     * 记录最近登录时间
     * <p>
     * 独立于 {@link #authenticate}：登录时间只是统计信息，写失败不应该让已经成功的登录失败。
     *
     * @param userId 用户 ID
     */
    void touchLastLogin(Long userId);

    /**
     * 修改显示名
     *
     * @param userId   用户 ID
     * @param nickname 新显示名，空白表示清空（回退登录名）
     * @return 更新后的用户
     */
    User updateNickname(Long userId, String nickname);

    /**
     * 修改密码
     *
     * @param userId      用户 ID
     * @param oldPassword 原密码
     * @param newPassword 新密码
     * @throws com.example.miniaagent.common.exception.BusinessException 400 原密码错误或新旧密码相同
     */
    void changePassword(Long userId, String oldPassword, String newPassword);
}
