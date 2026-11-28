package com.example.miniaagent.trace.infrastructure.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.miniaagent.trace.domain.ExecutionStep;
import com.example.miniaagent.trace.domain.ExecutionTrace;
import com.example.miniaagent.trace.domain.repository.TraceRepository;
import com.example.miniaagent.trace.infrastructure.mapper.ExecutionStepMapper;
import com.example.miniaagent.trace.infrastructure.mapper.ExecutionTraceMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 执行轨迹仓储的数据库实现（MyBatis-Plus）
 */
@Slf4j
@Repository
@RequiredArgsConstructor
public class DatabaseTraceRepository implements TraceRepository {

    /**
     * 单次查询上限，防止一次拉出整个会话的历史轨迹
     */
    private static final int MAX_LIMIT = 200;

    private final ExecutionTraceMapper traceMapper;
    private final ExecutionStepMapper stepMapper;

    @Override
    public boolean exists(String traceId) {
        return traceMapper.selectById(traceId) != null;
    }

    @Override
    public void insert(ExecutionTrace trace) {
        log.debug("Insert execution trace: traceId={}", trace.getTraceId());
        traceMapper.insert(trace);
    }

    @Override
    public void insertSteps(List<ExecutionStep> steps) {
        if (steps == null || steps.isEmpty()) {
            return;
        }
        // 计划最多 8 步（PlanResponseParser 限制），逐条 insert 足够，避免引入批量 API 的额外复杂度
        steps.forEach(stepMapper::insert);
    }

    @Override
    public ExecutionTrace findById(String traceId) {
        return traceMapper.selectById(traceId);
    }

    @Override
    public List<ExecutionStep> findSteps(String traceId) {
        return stepMapper.selectList(new LambdaQueryWrapper<ExecutionStep>()
                .eq(ExecutionStep::getTraceId, traceId)
                .orderByAsc(ExecutionStep::getStepIndex));
    }

    @Override
    public List<ExecutionTrace> findRecentByConversation(String conversationId, String userId, int limit) {
        int safeLimit = Math.min(Math.max(limit, 1), MAX_LIMIT);
        return traceMapper.selectList(new LambdaQueryWrapper<ExecutionTrace>()
                .eq(ExecutionTrace::getConversationId, conversationId)
                // userId 为 null 时不加条件：管理员视角，语义与「不过滤」一致
                .eq(userId != null, ExecutionTrace::getUserId, userId)
                .orderByDesc(ExecutionTrace::getCreateTime)
                .last("LIMIT " + safeLimit));
    }

    @Override
    public List<ExecutionTrace> findRecentByChain(String chainId, String userId, int limit) {
        int safeLimit = Math.min(Math.max(limit, 1), MAX_LIMIT);
        // 链内按时间正序：调用方要的是「先谁后谁」，不是最近优先
        return traceMapper.selectList(new LambdaQueryWrapper<ExecutionTrace>()
                .eq(ExecutionTrace::getChainId, chainId)
                .eq(userId != null, ExecutionTrace::getUserId, userId)
                .orderByAsc(ExecutionTrace::getCreateTime)
                .last("LIMIT " + safeLimit));
    }
}
