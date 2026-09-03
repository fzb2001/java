package com.example.miniaagent.memory;

import com.example.miniaagent.llm.LlmClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Conversation Summary 服务
 * <p>
 * 采用增量 Summary：Old Summary + 自上次 Summary 后新增的 Messages → LLM → New Summary。
 * 禁止每次重新读取全部历史消息进行 Summary。
 * <p>
 * 关键约束：
 * - 异步执行，不阻塞用户当前 LLM 请求
 * - 同一 Conversation 同时只允许一个 Summary 任务（进程内并发控制，不引入分布式锁）
 * - Summary 失败不影响用户对话：保留旧 summary / summaryMessageId，记录日志，后续可重试
 * <p>
 * 职责边界：SummaryService 只负责摘要生成与更新；
 * Conversation / Message 的持久化与查询由 ConversationMemory 负责。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SummaryService {

    private static final String SUMMARY_SYSTEM_PROMPT =
            "你是一个专业的对话记忆压缩助手。你的任务是把对话压缩成简洁、完整、可长期使用的记忆摘要，"
            + "供 AI 在后续对话中调用。你只做摘要，不参与对话。";

    private final ConversationMemory memory;
    private final LlmClient llmClient;
    private final SummaryProperties properties;
    private final TaskExecutor taskExecutor;

    /** 正在执行 Summary 的会话集合（进程内并发控制） */
    private final Set<String> running = ConcurrentHashMap.newKeySet();

    /**
     * 触发检查：累计新增消息达到触发阈值时，异步启动 Summary 任务。
     * 由对话流程在每轮结束后调用，不阻塞调用方。
     *
     * @param conversationId 会话 ID
     */
    public void maybeTrigger(String conversationId) {
        if (!properties.isEnabled()) {
            return;
        }
        // 并发控制：同一会话已有 Summary 任务在跑则跳过
        if (running.contains(conversationId)) {
            return;
        }

        long newCount;
        try {
            Conversation conv = memory.getConversation(conversationId);
            if (conv == null) {
                return;
            }
            newCount = memory.countMessagesAfter(conversationId, conv.getSummaryMessageId());
        } catch (Exception e) {
            log.warn("Summary trigger check failed for conversation {}: {}", conversationId, e.getMessage());
            return;
        }

        // 1 轮 = User + Assistant（2 条消息）
        if (newCount < properties.getTriggerRounds() * 2L) {
            return;
        }

        if (!running.add(conversationId)) {
            return;
        }
        log.info("Trigger summary for conversation {} ({} new messages since last summary)", conversationId, newCount);
        taskExecutor.execute(() -> {
            try {
                runSummary(conversationId);
            } catch (Exception e) {
                log.error("Summary task failed for conversation {}: {}", conversationId, e.getMessage(), e);
            } finally {
                running.remove(conversationId);
            }
        });
    }

    /**
     * 执行增量 Summary：
     * 获取旧摘要 → 查询断点后新增消息 → 构建 Prompt → 调 LLM → 更新 summary + summaryMessageId。
     * 失败时保留旧值，仅记录日志。
     */
    private void runSummary(String conversationId) {
        try {
            Conversation conv = memory.getConversation(conversationId);
            if (conv == null) {
                return;
            }
            String oldSummary = conv.getSummary();
            Long afterId = conv.getSummaryMessageId();

            // 只查询上一次 Summary 之后新增的消息
            List<Message> newMessages = memory.getMessagesAfter(conversationId, afterId);
            if (newMessages.isEmpty()) {
                return;
            }

            String newSummary = generateSummary(oldSummary, newMessages);

            // 更新完整摘要 + 摘要断点（最后一条已覆盖消息）
            Long lastMessageId = newMessages.get(newMessages.size() - 1).getId();
            memory.updateSummary(conversationId, newSummary, lastMessageId);
            log.info("Summary updated for conversation {} (covered up to message {})",
                    conversationId, lastMessageId);
        } catch (Exception e) {
            // 失败：保留旧 summary / summaryMessageId，记录错误日志，后续可重新执行
            log.error("Summary generation failed for conversation {}: {}", conversationId, e.getMessage(), e);
        }
    }

    /**
     * 生成完整的新摘要：基于 Old Summary + New Messages，不允许只总结新增消息，不得虚构。
     */
    private String generateSummary(String oldSummary, List<Message> newMessages) {
        String prompt = buildSummaryPrompt(oldSummary, newMessages);
        return llmClient.chat(SUMMARY_SYSTEM_PROMPT, prompt);
    }

    private String buildSummaryPrompt(String oldSummary, List<Message> newMessages) {
        StringBuilder sb = new StringBuilder();
        sb.append("你正在为一个对话维护一份\"长期记忆摘要\"。请基于【旧摘要】和【新增对话消息】，")
                .append("生成一份全新的、合并后的完整摘要。\n\n");
        sb.append("## 必须保留的信息\n");
        sb.append("- 用户身份与个人事实（姓名、职业、偏好、背景等）\n");
        sb.append("- 用户明确表达的需求、目标、决定\n");
        sb.append("- 任务进展状态（已做了什么、进行到哪一步、还有哪些待办）\n");
        sb.append("- 关键的技术细节、约定、专用名词\n");
        sb.append("- 双方达成的共识和承诺\n\n");
        sb.append("## 应该压缩或省略的信息\n");
        sb.append("- 助手客套话、寒暄、寒暄式提问（如\"有什么我可以帮你的吗\"）\n");
        sb.append("- 已经过时或被后续对话更新的临时信息\n\n");
        sb.append("## 合并规则\n");
        sb.append("- 新摘要 = 旧摘要中的有效信息 + 新增消息中的新信息，去重合并\n");
        sb.append("- 同一主题的信息合并到同一条，不要重复\n");
        sb.append("- 被后续对话取代的旧信息可以更新或删除\n\n");
        sb.append("## 输出格式\n");
        sb.append("- 用简洁的中文，以\"- \"开头的要点列表\n");
        sb.append("- 每条要点只陈述一个事实或状态\n");
        sb.append("- 整体控制在 5~15 条要点\n\n");
        sb.append("## 禁止\n");
        sb.append("- 不得虚构旧摘要和新增消息中不存在的信息\n");
        sb.append("- 不要照抄对话原文，用简洁的第三人称转述\n");
        sb.append("- 不要输出\"我可以帮你…\"这类助手客套话\n\n");
        sb.append("【旧摘要】\n");
        sb.append(oldSummary == null || oldSummary.isBlank() ? "（无）" : oldSummary).append("\n\n");
        sb.append("【新增对话消息】\n");
        for (Message m : newMessages) {
            sb.append(m.getRole()).append(": ").append(m.getContent()).append("\n");
        }
        return sb.toString();
    }
}
