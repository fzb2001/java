package com.example.miniaagent.memory.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 会话消息
 * <p>
 * 消息是原子事实，只追加、不修改。id 自增保证同一会话内的顺序稳定
 * （DATETIME 只精确到秒，同秒多条消息靠时间戳排序不可靠）。
 */
@Data
@TableName("chat_message")
public class ChatMessage {

    /**
     * 消息 ID（自增）
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属会话 ID
     */
    @TableField("conversation_id")
    private String conversationId;

    /**
     * 角色：user / assistant / system
     */
    @TableField("role")
    private String role;

    /**
     * 消息内容
     */
    @TableField("content")
    private String content;

    /**
     * 关联的执行 traceId（用于从消息反查执行轨迹）
     */
    @TableField("trace_id")
    private String traceId;

    /**
     * 创建时间
     */
    @TableField("create_time")
    private LocalDateTime createTime;
}
