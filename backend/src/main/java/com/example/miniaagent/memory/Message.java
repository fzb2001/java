package com.example.miniaagent.memory;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 一条对话消息（V2：持久化实体）
 * <p>
 * V1 只有 role + content；V2 持久化后增加数据库真正需要的信息：
 * id、conversationId、createdAt。
 * <p>
 * 角色暂时只支持 user / assistant。tokenCount / embedding / toolCall 等暂不引入。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@TableName("message")
public class Message {

    /** 数据库主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 业务会话 ID（关联 conversation.conversation_id） */
    @TableField("conversation_id")
    private String conversationId;

    /** 消息角色：user / assistant */
    private String role;

    /** 消息内容 */
    private String content;

    /** 创建时间 */
    @TableField("created_at")
    private LocalDateTime createdAt;

    /**
     * 便捷构造器：仅用于组装消息（如 stateless 单轮对话时的临时 Message）
     *
     * @param role    角色
     * @param content 内容
     */
    public Message(String role, String content) {
        this.role = role;
        this.content = content;
    }
}
