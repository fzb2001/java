package com.example.miniaagent.agent.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * Agent 领域对象
 * <p>
 * 表示一个 Agent 的静态定义（Definition），用于描述 Agent 的身份信息，而不是执行逻辑。
 * Agent 可以来源于数据库、JSON、YAML、配置中心、Git 等多种数据源。
 */
@Data
@TableName("agent")
public class Agent {

    /**
     * 主键 ID
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 创建者用户 ID
     * <p>
     * {@code null} 表示平台内置：所有人都能看到并使用，但只有管理员能修改。
     * 这个语义让「老数据没有归属」不需要专门的数据迁移，也让新注册用户
     * 一进来就有可用的示例 Agent，而不是面对一个空列表。
     */
    @TableField("owner_id")
    private Long ownerId;

    /**
     * Agent 名称
     */
    @TableField("name")
    private String name;

    /**
     * Agent 描述信息
     */
    @TableField("description")
    private String description;

    /**
     * 系统提示词，用于指导 Agent 的行为和角色设定
     */
    @TableField("system_prompt")
    private String systemPrompt;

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