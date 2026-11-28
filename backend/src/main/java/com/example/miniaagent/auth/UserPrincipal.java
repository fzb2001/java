package com.example.miniaagent.auth;

import com.example.miniaagent.user.domain.User;
import com.example.miniaagent.user.domain.UserRole;

/**
 * 已认证用户
 * <p>
 * 从 JWT 解析出来、供业务层使用的最小身份信息。
 * 刻意不带 {@code passwordHash}：它会随 {@link UserContext} 流过 Controller / Service，
 * 任何一次日志打印都可能把哈希写进日志文件。
 *
 * @param id       用户 ID
 * @param username 登录名
 * @param nickname 显示名（可能为空）
 * @param role     角色
 */
public record UserPrincipal(Long id, String username, String nickname, UserRole role) {

    /**
     * 由实体构造
     *
     * @param user 用户实体
     * @return 身份对象
     */
    public static UserPrincipal of(User user) {
        return new UserPrincipal(user.getId(), user.getUsername(), user.getNickname(),
                UserRole.of(user.getRole()));
    }

    /**
     * 是否管理员
     *
     * @return true 表示可跨用户访问数据
     */
    public boolean isAdmin() {
        return role == UserRole.ADMIN;
    }

    /**
     * 展示名：昵称为空时回退登录名
     *
     * @return 可展示的名字
     */
    public String displayName() {
        return nickname == null || nickname.isBlank() ? username : nickname;
    }
}
