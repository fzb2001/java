package com.example.miniaagent.memory.service;

import com.example.miniaagent.agent.domain.ConversationTurn;
import com.example.miniaagent.memory.domain.ChatMessage;

import java.util.List;

/**
 * 记忆服务
 * <p>
 * 对外暴露三类能力：
 * - 读取历史窗口（供执行前注入 Planner）
 * - 追加一轮消息（执行后落库）
 * - 查询会话消息（供网页端展示历史对话）
 * <p>
 * 具体存储实现由仓储层决定，本接口不感知 MySQL / Redis 等细节。
 */
public interface MemoryService {

    /**
     * 加载会话最近 N 条历史，按时间正序返回
     *
     * @param conversationId 会话 ID
     * @return 历史消息；会话 ID 为空时返回空列表
     */
    List<ConversationTurn> loadWindow(String conversationId);

    /**
     * 追加用户消息（同时确保会话存在，标题取首条用户消息截断）
     *
     * @param conversationId 会话 ID
     * @param agentId        Agent ID
     * @param userId         用户标识
     * @param content        消息内容
     * @param traceId        本次执行 traceId
     */
    void appendUserMessage(String conversationId, Long agentId, String userId, String content, String traceId);

    /**
     * 追加助手消息（会话不存在时也会创建，标题留空）
     *
     * @param conversationId 会话 ID
     * @param agentId        Agent ID
     * @param userId         用户标识
     * @param content        消息内容
     * @param traceId        本次执行 traceId
     */
    void appendAssistantMessage(String conversationId, Long agentId, String userId, String content, String traceId);

    /**
     * 查询会话消息，按时间正序（旧 → 新）返回
     * <p>
     * 与 {@link #loadWindow(String)} 的区别：本方法用于**展示**，保留消息 ID、traceId 与时间，
     * 且条数由调用方指定；窗口加载用于**喂给模型**，只取角色与内容。
     *
     * @param conversationId 会话 ID
     * @param limit          最大条数；<=0 用默认值，超过上限按上限处理
     * @return 消息列表；会话 ID 为空或会话不存在时返回空列表
     */
    List<ChatMessage> listMessages(String conversationId, int limit);

    /**
     * 判断会话能否被指定用户访问
     * <p>
     * 会话不存在时返回 true：前端先用 UUID 开会话、首条消息才落库，
     * 这个窗口期里「查不到」是正常状态，不应当当成越权。
     * 会话存在但 {@code user_id} 为空（登录体系上线前的历史数据）时返回 false，
     * 只有管理员能看到。
     *
     * @param conversationId 会话 ID
     * @param userId         当前用户 ID
     * @return 可访问返回 true
     */
    boolean isAccessibleBy(String conversationId, String userId);
}
