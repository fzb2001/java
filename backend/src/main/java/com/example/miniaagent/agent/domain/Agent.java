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