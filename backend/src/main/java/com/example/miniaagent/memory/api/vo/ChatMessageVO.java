package com.example.miniaagent.memory.api.vo;

import com.example.miniaagent.memory.domain.ChatMessage;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 会话消息返回对象
 * <p>
 * 只暴露客户端渲染一段对话所需的字段。
 * <p>
 * 注意 {@code content} 是**这一轮的结论**（用户原话或 Agent 最终报告），
 * 不是推理过程：每一步用了哪个工具、耗时多少、为什么这么选，保存在执行轨迹里，
 * 由后续的 Trace 查询接口提供（M2），不在消息表里。
 */
@Data
public class ChatMessageVO {

    /**
     * 消息 ID（自增，会话内按它排序）
     */
    private Long id;

    /**
     * 角色：user / assistant / system
     */
    private String role;

    /**
     * 消息内容（用户原话或最终报告）
     */
    private String content;

    /**
     * 本轮执行的 traceId，用于反查执行轨迹
     */
    private String traceId;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

    /**
     * 由领域对象转换为返回对象
     *
     * @param message 消息实体
     * @return 返回对象；入参为 null 时返回 null
     */
    public static ChatMessageVO from(ChatMessage message) {
        if (message == null) {
            return null;
        }
        ChatMessageVO vo = new ChatMessageVO();
        vo.setId(message.getId());
        vo.setRole(message.getRole());
        vo.setContent(message.getContent());
        vo.setTraceId(message.getTraceId());
        vo.setCreateTime(message.getCreateTime());
        return vo;
    }
}
