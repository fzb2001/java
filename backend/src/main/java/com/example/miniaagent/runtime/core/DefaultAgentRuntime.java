package com.example.miniaagent.runtime.core;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.llm.LlmCallStats;
import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.model.PlanStepStatus;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import com.example.miniaagent.runtime.core.lifecycle.RuntimeLifecycle;
import com.example.miniaagent.trace.service.TraceService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Agent Runtime 实现类
 * <p>
 * 整个 Runtime 的总调度器，负责管理执行生命周期。
 * 不再直接调用 Pipeline，而是通过 Lifecycle 管理执行流程。
 * <p>
 * 执行流程：
 * Lifecycle.start() → Lifecycle.execute() → 按 result.success 走 Lifecycle.finish() / Lifecycle.failed()
 * <p>
 * 收口职责：执行结束后统一回填 LLM 统计并落库执行轨迹。放在这里而不是 Pipeline 节点，
 * 是因为 modelName / tokenUsage 要等 Pipeline 跑完才由本类回填，节点落库会写入空统计。
 */
@Slf4j
@Component
public class DefaultAgentRuntime implements AgentRuntime {

    private final RuntimeLifecycle lifecycle;
    private final TraceService traceService;

    /**
     * 生产用构造器：轨迹落库开启
     *
     * @param lifecycle    生命周期
     * @param traceService 轨迹服务
     */
    @Autowired
    public DefaultAgentRuntime(RuntimeLifecycle lifecycle, TraceService traceService) {
        this.lifecycle = lifecycle;
        this.traceService = traceService;
    }

    /**
     * 测试用构造器：不落库
     * <p>
     * 单测不启动数据库，也不想为每个用例准备 TraceService 替身。
     *
     * @param lifecycle 生命周期
     */
    public DefaultAgentRuntime(RuntimeLifecycle lifecycle) {
        this(lifecycle, null);
    }

    @Override
    public RuntimeResult execute(Agent agent, AgentContext context) {
        log.info("========== Runtime Started ==========");
        log.info("Agent: {}", agent.getName());
        log.info("ConversationId: {}", context.getConversationId());

        RuntimeResult result = new RuntimeResult();
        result.setAgentId(agent.getId());
        result.setConversationId(context.getConversationId());
        result.setTraceId(context.getTraceId());
        result.setStartTime(System.currentTimeMillis());

        try {
            result = lifecycle.start(agent, context, result);
            result = lifecycle.execute(agent, context, result);

            // Pipeline 计划模式 Fail-Fast 时不抛异常，而是把 result.success 置为 false 后返回。
            // 此处必须按失败分支收尾，否则 finish() 会把失败覆盖成成功，四套状态互相矛盾。
            if (Boolean.FALSE.equals(result.getSuccess())) {
                Exception cause = new IllegalStateException(
                        result.getErrorMessage() != null ? result.getErrorMessage() : "Pipeline 执行失败");
                result = lifecycle.failed(agent, context, result, cause);
            } else {
                result = lifecycle.finish(agent, context, result);
            }
        } catch (Exception e) {
            result = lifecycle.failed(agent, context, result, e);
        }

        result.setEndTime(System.currentTimeMillis());
        result.setDuration(result.getEndTime() - result.getStartTime());
        backfillLlmStats(result, context);

        // 在 stats 回填之后再落库，否则 modelName / token 会是空值。
        // 同时兜住「规划阶段就抛异常」的早退路径：那时没有经过 Pipeline 节点。
        persistTraceQuietly(context, result);

        log.info("========== Runtime 执行结束 ==========");
        log.info("Duration: {}ms", result.getDuration());

        return result;
    }

    /**
     * 回填 LLM 统计与工具调用次数
     * <p>
     * 放在 Runtime 而不是各个节点里，因为这里是两条链路（同步 / 流式）的唯一公共收口，
     * 且此时计划已执行完、统计已累计完毕。
     *
     * @param result  执行结果
     * @param context 上下文
     */
    private void backfillLlmStats(RuntimeResult result, AgentContext context) {
        LlmCallStats stats = context.getLlmCallStats();
        // 没有拿到 usage 时保持 null，不伪造 0——前端与以后的成本统计都需要区分「零消耗」和「未知」
        result.setTokenUsage(stats.totalTokensOrNull());
        result.setModelName(stats.modelNameOrNull());
        result.setToolCalls(countSucceededSteps(result.getPlan()));
    }

    private Integer countSucceededSteps(ExecutionPlan plan) {
        if (plan == null || plan.getSteps() == null) {
            return null;
        }
        return (int) plan.getSteps().stream()
                .filter(step -> step.getStatus() == PlanStepStatus.SUCCESS)
                .count();
    }

    /**
     * 轨迹落库兜底
     * <p>
     * 轨迹是观测能力，落库失败绝不能影响已经成功的请求：只记 warn。
     * traceId 为空（单测直接构造 Context）时由 TraceService 自行跳过。
     *
     * @param context 执行上下文
     * @param result  执行结果
     */
    private void persistTraceQuietly(AgentContext context, RuntimeResult result) {
        if (traceService == null) {
            return;
        }
        try {
            traceService.persist(context, result);
        } catch (Exception e) {
            log.warn("轨迹落库失败，已忽略: traceId={}", context.getTraceId(), e);
        }
    }
}