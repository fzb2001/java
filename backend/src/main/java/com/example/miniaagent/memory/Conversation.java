package com.example.miniaagent.memory;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 一次对话的容器（V2：持久化实体）
 * <p>
 * 一个用户可有多个会话，一个会话含多条消息（1:N）。
 * <p>
 * 注意区分：
 * - id（数据库主键，内部使用）
 * - conversationId（业务标识，系统对外使用）
 */
@Data
@TableName("conversation")
public class Conversation {

    /** 数据库主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 业务会话 ID */
    @TableField("conversation_id")
    private String conversationId;

    /** 用户 ID */
    @TableField("user_id")
    private Long userId;

    /** Agent ID */
    @TableField("agent_id")
    private Long agentId;

    /** 会话标题 */
    private String title;

    /** 创建时间 */
    @TableField("created_at")
    private LocalDateTime createdAt;

    /** 更新时间 */
    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
