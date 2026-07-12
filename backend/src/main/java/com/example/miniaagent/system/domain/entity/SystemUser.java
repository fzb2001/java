package com.example.miniaagent.system.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 系统用户实体类
 * <p>
 * 映射数据库表 system_user，存储系统用户信息。
 */
@Data
@TableName("system_user")
public class SystemUser {

    /**
     * 主键 ID，自增
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 用户名，用于登录
     */
    @TableField("username")
    private String username;

    /**
     * 用户昵称，用于显示
     */
    @TableField("nickname")
    private String nickname;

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
}