package com.example.miniaagent.memory.service;

import com.example.miniaagent.agent.domain.ConversationTurn;

import java.util.List;

/**
 * 记忆服务
 * <p>
 * 对外只暴露两个能力：
 * - 读取历史窗口（供执行前注入 Planner）
 * - 追加一轮消息（执行后落库）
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
}
