package com.example.miniaagent.llm;

import com.example.miniaagent.agent.domain.ConversationTurn;
import org.springframework.util.StringUtils;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/**
 * 把会话历史渲染成提示词里的一段文本
 * <p>
 * 两个取舍：
 * - **不塞成 assistant 消息**：历史里的 assistant 是散文式报告，放进消息列表会让小模型
 *   模仿它而破坏「只输出 JSON」的约定，因此只作为用户消息里的一段文本；
 * - **从最新往回取**：预算不够时优先保留最近几轮，再恢复正序，保证「刚才说了什么」一定在。
 * <p>
 * 规划器（理解指代）与作答节点（延续上下文）共用同一套渲染，避免两处规则漂移。
 */
public final class HistoryTextRenderer {

    /**
     * 单条历史消息的最大字符数：报告动辄数百字，截断只保留开头结论
     */
    public static final int MAX_SINGLE_MESSAGE_CHARS = 200;

    private HistoryTextRenderer() {
    }

    /**
     * 渲染历史对话
     *
     * @param history  会话历史（时间正序）
     * @param maxChars 字符预算，<=0 表示不带历史
     * @return 形如 "用户: …\n助手: …" 的文本；无内容时返回空串
     */
    public static String render(List<ConversationTurn> history, int maxChars) {
        if (history == null || history.isEmpty() || maxChars <= 0) {
            return "";
        }
        Deque<String> lines = new ArrayDeque<>();
        int used = 0;
        for (int i = history.size() - 1; i >= 0; i--) {
            ConversationTurn turn = history.get(i);
            if (turn == null || !StringUtils.hasText(turn.content())) {
                continue;
            }
            String line = roleLabel(turn.role()) + ": " + clip(turn.content());
            if (used + line.length() > maxChars && !lines.isEmpty()) {
                break;
            }
            lines.addFirst(line);
            used += line.length() + 1;
        }
        return String.join("\n", lines);
    }

    /**
     * 角色转中文标签，保持提示词可读
     */
    public static String roleLabel(String role) {
        if ("user".equalsIgnoreCase(role)) {
            return "用户";
        }
        if ("assistant".equalsIgnoreCase(role)) {
            return "助手";
        }
        return role == null ? "未知" : role;
    }

    /**
     * 单条消息压成一行并截断：报告里的换行与缩进对理解上下文没有价值，只会浪费预算
     */
    public static String clip(String content) {
        String text = content.replaceAll("\\s+", " ").trim();
        if (text.length() <= MAX_SINGLE_MESSAGE_CHARS) {
            return text;
        }
        return text.substring(0, MAX_SINGLE_MESSAGE_CHARS) + "…";
    }
}
