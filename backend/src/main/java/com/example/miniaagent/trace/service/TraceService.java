package com.example.miniaagent.trace.service;

import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import com.example.miniaagent.trace.domain.ExecutionTrace;
import com.example.miniaagent.trace.domain.TraceDetail;

import java.util.List;
import java.util.Optional;

/**
 * 执行轨迹服务
 * <p>
 * 写入侧只有一个职责：把请求级的 {@code ExecutionHistory} 落成两张表；
 * 查询侧提供「按 traceId 看详情」与「按会话看列表」。
 */
public interface TraceService {

    /**
     * 持久化本次执行轨迹
     * <p>
     * 幂等：同一 traceId 已落库时直接返回，因此正常路径与 Runtime 兜底可以都调用。
     * 无 traceId 时跳过（例如单测直接构造 Context）。
     *
     * @param context 执行上下文
     * @param result  执行结果（含计划、耗时、LLM 统计）
     */
    void persist(AgentContext context, RuntimeResult result);

    /**
     * 查询单条轨迹详情
     *
     * @param traceId 执行链路 ID
     * @return 轨迹与步骤；不存在返回空
     */
    Optional<TraceDetail> find(String traceId);

    /**
     * 查询某会话最近的轨迹列表（不含步骤）
     *
     * @param conversationId 会话 ID
     * @param userId         归属过滤；null 表示不限制（管理员）
     * @param limit          数量上限
     * @return 轨迹列表，按创建时间倒序
     */
    List<ExecutionTrace> listByConversation(String conversationId, String userId, int limit);

    /**
     * 查询一条协作链的全部轨迹（按执行顺序）
     *
     * @param chainId 协作链 ID
     * @param userId  归属过滤；null 表示不限制（管理员）
     * @param limit   数量上限
     * @return 轨迹列表
     */
    List<ExecutionTrace> listByChain(String chainId, String userId, int limit);
}
