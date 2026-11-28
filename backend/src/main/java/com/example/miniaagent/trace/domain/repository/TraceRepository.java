package com.example.miniaagent.trace.domain.repository;

import com.example.miniaagent.trace.domain.ExecutionStep;
import com.example.miniaagent.trace.domain.ExecutionTrace;

import java.util.List;

/**
 * 执行轨迹仓储
 * <p>
 * 只追加、不修改：轨迹是事实记录，允许没有记录（未配置 LLM、落库失败），
 * 但不允许被后续请求改写。
 */
public interface TraceRepository {

    /**
     * 判断轨迹是否已落库（用于幂等：正常路径与 Runtime 兜底都会调用 persist）
     *
     * @param traceId 执行链路 ID
     * @return 已存在返回 true
     */
    boolean exists(String traceId);

    /**
     * 写入轨迹汇总行
     *
     * @param trace 汇总行
     */
    void insert(ExecutionTrace trace);

    /**
     * 批量写入步骤
     *
     * @param steps 步骤列表，允许为空
     */
    void insertSteps(List<ExecutionStep> steps);

    /**
     * 按 traceId 查询汇总行
     *
     * @param traceId 执行链路 ID
     * @return 汇总行，不存在返回 null
     */
    ExecutionTrace findById(String traceId);

    /**
     * 按 traceId 查询步骤（按 stepIndex 正序）
     *
     * @param traceId 执行链路 ID
     * @return 步骤列表，不存在返回空列表
     */
    List<ExecutionStep> findSteps(String traceId);

    /**
     * 查询某会话最近若干条轨迹（不含步骤）
     *
     * @param conversationId 会话 ID
     * @param userId         归属过滤；null 表示不限制（管理员视角）
     * @param limit          数量上限
     * @return 轨迹列表，按创建时间倒序
     */
    List<ExecutionTrace> findRecentByConversation(String conversationId, String userId, int limit);

    /**
     * 查询一条协作链的全部轨迹（按创建时间正序，即执行顺序）
     *
     * @param chainId 协作链 ID
     * @param userId  归属过滤；null 表示不限制（管理员视角）
     * @param limit   数量上限
     * @return 轨迹列表
     */
    List<ExecutionTrace> findRecentByChain(String chainId, String userId, int limit);
}
