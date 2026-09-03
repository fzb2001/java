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

    /**
     * 会话持久记忆（摘要）
     * <p>
     * 用于保存当前对话的持久记忆，由 SummaryService 增量生成。
     */
    private String summary;

    /**
     * 摘要已覆盖到的最后一条消息 ID
     * <p>
     * 增量 Summary 的断点：只对 summaryMessageId 之后新增的消息做增量摘要。
     */
    @TableField("summary_message_id")
    private Long summaryMessageId;

    /** 创建时间 */
    @TableField("created_at")
    private LocalDateTime createdAt;

    /** 更新时间 */
    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
