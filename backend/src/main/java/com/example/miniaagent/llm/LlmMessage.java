package com.example.miniaagent.llm;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * LLM 消息
 * <p>
 * 对应 OpenAI Chat Completions 的 message 结构。三种形态：
 * <ul>
 *   <li>普通对话：system / user / assistant，只有 content</li>
 *   <li>assistant 发起工具调用：{@link #getToolCalls()} 非空，content 可能为空</li>
 *   <li>工具结果回灌：role=tool，{@link #getToolCallId()} 指向被回应的那次调用</li>
 * </ul>
 * <p>
 * 工具结果必须是独立消息而不是拼进 user 文本：协议要求按 {@code tool_call_id} 与调用配对，
 * 拼成文本会丢掉这层对应关系，多工具并行时模型无法区分哪段结果是哪个工具的。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LlmMessage {

    /**
     * 角色：system / user / assistant / tool
     */
    private String role;

    /**
     * 消息内容
     */
    private String content;

    /**
     * assistant 消息携带的工具调用；其他角色为 null
     */
    private List<LlmToolCall> toolCalls;

    /**
     * tool 消息对应的调用 ID；其他角色为 null
     */
    private String toolCallId;

    public LlmMessage(String role, String content) {
        this.role = role;
        this.content = content;
    }

    public static LlmMessage system(String content) {
        return new LlmMessage("system", content);
    }

    public static LlmMessage user(String content) {
        return new LlmMessage("user", content);
    }

    public static LlmMessage assistant(String content) {
        return new LlmMessage("assistant", content);
    }

    /**
     * assistant 决定调用工具
     *
     * @param content   伴随文本，可能为空
     * @param toolCalls 本轮发起的调用
     */
    public static LlmMessage assistantToolCalls(String content, List<LlmToolCall> toolCalls) {
        LlmMessage message = new LlmMessage("assistant", content == null ? "" : content);
        message.setToolCalls(toolCalls);
        return message;
    }

    /**
     * 回灌一次工具执行结果
     *
     * @param toolCallId 对应的调用 ID
     * @param content    结果文本（失败时以 ERROR: 开头）
     */
    public static LlmMessage tool(String toolCallId, String content) {
        LlmMessage message = new LlmMessage("tool", content == null ? "" : content);
        message.setToolCallId(toolCallId);
        return message;
    }
}
