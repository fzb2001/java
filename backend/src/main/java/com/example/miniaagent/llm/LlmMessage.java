package com.example.miniaagent.llm;

import com.example.miniaagent.memory.Message;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 对话消息（OpenAI Chat Completions 协议中的一条消息）
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LlmMessage {

    /** 角色：system / user / assistant */
    private String role;

    /** 消息内容 */
    private String content;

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
     * 由系统提示词 + 记忆消息列表组装 LlmMessage 列表。
     * <p>
     * 用于把 Memory 的 {@link Message} 转换为 {@link LlmMessage}，保持 Memory 与 LLM 解耦。
     *
     * @param systemPrompt 系统提示词（可为空）
     * @param messages     记忆中的消息列表（含刚追加的用户消息）
     * @return LlmMessage 列表
     */
    public static List<LlmMessage> fromMessages(String systemPrompt, List<Message> messages) {
        List<LlmMessage> list = new ArrayList<>();
        if (systemPrompt != null && !systemPrompt.isBlank()) {
            list.add(system(systemPrompt));
        }
        if (messages != null) {
            for (Message m : messages) {
                list.add(new LlmMessage(m.getRole(), m.getContent()));
            }
        }
        return list;
    }

    /**
     * 按 ContextWindow 规定顺序组装 LlmMessage：
     * System Prompt → Conversation Summary → History Messages → Current User Input
     *
     * @param systemPrompt       系统提示词
     * @param conversationSummary 会话长期记忆摘要（可为空）
     * @param history            最近历史消息（时间正序）
     * @param currentUserInput   当前用户输入
     * @return LlmMessage 列表
     */
    public static List<LlmMessage> fromContext(String systemPrompt, String conversationSummary,
                                               List<Message> history, String currentUserInput) {
        List<LlmMessage> list = new ArrayList<>();
        if (systemPrompt != null && !systemPrompt.isBlank()) {
            list.add(system(systemPrompt));
        }
        if (conversationSummary != null && !conversationSummary.isBlank()) {
            list.add(system("以下是本次对话的长期记忆摘要，供回答时参考：\n" + conversationSummary));
        }
        if (history != null) {
            for (Message m : history) {
                list.add(new LlmMessage(m.getRole(), m.getContent()));
            }
        }
        if (currentUserInput != null && !currentUserInput.isBlank()) {
            list.add(user(currentUserInput));
        }
        return list;
    }
}
