package com.example.miniaagent.memory.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 会话
 * <p>
 * 会话是消息的容器，负责标题、归属与最后活跃时间。
 * 主键由前端生成（UUID），采用「首条消息到达时才创建」的懒实例化策略，
 * 避免用户点开面板但没发消息就产生空会话。
 * <p>
 * 注意：会话是事实数据，摘要等派生数据不放在本表（后续单独建表）。
 */
@Data
@TableName("conversation")
public class Conversation {

    /**
     * 会话 ID（前端生成的 UUID）
     */
    @TableId(type = IdType.INPUT)
    private String id;

    /**
     * 所属 Agent ID
     */
    @TableField("agent_id")
    private Long agentId;

    /**
     * 用户标识
     */
    @TableField("user_id")
    private String userId;

    /**
     * 会话标题（当前取首条用户消息截断，摘要功能上线后再优化）
     */
    @TableField("title")
    private String title;

    /**
     * 创建时间
     */
    @TableField("create_time")
    private LocalDateTime createTime;

    /**
     * 最后活跃时间
     */
    @TableField("update_time")
    private LocalDateTime updateTime;
}
