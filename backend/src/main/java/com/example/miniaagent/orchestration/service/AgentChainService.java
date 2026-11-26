package com.example.miniaagent.orchestration.service;

import com.example.miniaagent.orchestration.domain.ChainResult;

import java.util.List;

/**
 * Agent 串行协作编排
 * <p>
 * 只做 PRD M4 的最小闭环：多个 Agent 按顺序执行，前一个的输出进入后一个的输入。
 * 不做 DAG、不做并行、不做协商——那属于另一个复杂度层级。
 */
public interface AgentChainService {

    /**
     * 串行执行一条协作链
     *
     * @param agentIds       参与协作的 Agent ID 列表（按执行顺序）；为空时取库中前两个
     * @param conversationId 会话 ID；为空时用 chainId 兜底
     * @param userInput      用户原始请求
     * @param userId         发起人
     * @return 协作结果
     */
    ChainResult run(List<Long> agentIds, String conversationId, String userInput, String userId);
}
