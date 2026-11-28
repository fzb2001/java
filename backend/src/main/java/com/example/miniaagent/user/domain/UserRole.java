package com.example.miniaagent.user.domain;

/**
 * 用户角色
 * <p>
 * V3 只有两档，够用且不需要权限表：
 * - {@link #ADMIN}：可查看与操作所有用户的数据，用于排查问题
 * - {@link #USER}：只能看到自己的 Agent、会话与轨迹
 * <p>
 * 之所以用常量而不是直接写字符串，是因为角色会进入 JWT claim 与鉴权判断，
 * 拼错一个字母的表现是「静默失去权限」，很难排查。
 */
public enum UserRole {

    /**
     * 普通用户
     */
    USER,

    /**
     * 管理员
     */
    ADMIN;

    /**
     * 解析角色字符串，非法或为空时回退 {@link #USER}
     * <p>
     * 回退而不是抛异常：数据库里出现历史脏值时应按最小权限处理，
     * 不能让一条脏数据把登录流程打断。
     *
     * @param value 角色字符串
     * @return 角色枚举
     */
    public static UserRole of(String value) {
        if (value == null) {
            return USER;
        }
        try {
            return valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return USER;
        }
    }
}
