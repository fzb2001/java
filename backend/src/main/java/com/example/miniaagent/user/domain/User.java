package com.example.miniaagent.user.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 平台用户
 * <p>
 * 表名用 {@code app_user} 而不是 {@code user}：后者在 MySQL 里是关键字，
 * 一旦将来换成需要转义的 SQL 方言或做逻辑迁移，会平白多出一类问题。
 * <p>
 * 密码只存 BCrypt 哈希，实体里不存在明文密码字段——这不是疏忽，
 * 而是让「不小心把用户对象序列化出去」也不会泄露口令。
 */
@Data
@TableName("app_user")
public class User {

    /**
     * 主键 ID
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 登录名，全局唯一
     */
    @TableField("username")
    private String username;

    /**
     * BCrypt 哈希（含盐，60 位）
     */
    @TableField("password_hash")
    private String passwordHash;

    /**
     * 显示名；为空时前端回退到 username
     */
    @TableField("nickname")
    private String nickname;

    /**
     * 角色：ADMIN / USER，见 {@link UserRole}
     */
    @TableField("role")
    private String role;

    /**
     * 状态：1 启用 / 0 停用
     */
    @TableField("status")
    private Integer status;

    /**
     * 最近登录时间，用于「这个号还在用吗」这类判断
     */
    @TableField("last_login_time")
    private LocalDateTime lastLoginTime;

    /**
     * 创建时间
     */
    @TableField("create_time")
    private LocalDateTime createTime;

    /**
     * 更新时间
     */
    @TableField("update_time")
    private LocalDateTime updateTime;

    /**
     * 是否启用
     */
    public boolean isEnabled() {
        return status != null && status == 1;
    }
}
