package com.example.miniaagent.trace.service.impl;

import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.agent.domain.ExecutionHistory;
import com.example.miniaagent.llm.LlmCallStats;
import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.model.PlanStatus;
import com.example.miniaagent.planner.model.PlanStep;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import com.example.miniaagent.trace.domain.ExecutionStep;
import com.example.miniaagent.trace.domain.ExecutionTrace;
import com.example.miniaagent.trace.domain.TraceDetail;
import com.example.miniaagent.trace.domain.repository.TraceRepository;
import com.example.miniaagent.trace.service.TraceService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 执行轨迹服务实现
 * <p>
 * 入参 / 出参按 JSON 字符串存储并截断：一条报告可能上万字，完整存进去会让单行膨胀到 MB 级，
 * 排查时也用不到全文。截断阈值 8KB 足够覆盖绝大多数工具输出。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TraceServiceImpl implements TraceService {

    /**
     * 单个入参 / 出参 JSON 的最大长度，超出截断
     */
    private static final int MAX_JSON_CHARS = 8 * 1024;

    /**
     * 截断标记，便于查询时一眼看出「这不是完整内容」
     */
    private static final String TRUNCATED_MARK = "…(truncated)";

    private final TraceRepository traceRepository;
    private final ObjectMapper objectMapper;

    @Override
    @Transactional
    public void persist(AgentContext context, RuntimeResult result) {
        String traceId = context.getTraceId();
        if (!StringUtils.hasText(traceId)) {
            log.debug("跳过轨迹落库：traceId 为空");
            return;
        }
        // 幂等：正常路径已在 Runtime 收口落库，兜底再调一次时直接返回
        if (traceRepository.exists(traceId)) {
            log.debug("跳过轨迹落库：已存在 traceId={}", traceId);
            return;
        }

        ExecutionPlan plan = result.getPlan();
        boolean success = Boolean.TRUE.equals(result.getSuccess());

        ExecutionTrace trace = new ExecutionTrace();
        trace.setTraceId(traceId);
        trace.setConversationId(context.getConversationId());
        trace.setChainId(context.getChainId());
        // 归属落库：查询侧靠这一列做隔离，缺失会表现为「轨迹查不到」
        trace.setUserId(context.getUserId());
        trace.setAgentId(context.getAgentId());
        trace.setUserInput(context.getUserInput());
        trace.setStatus(resolveStatus(plan, success));
        trace.setSuccess(success);
        trace.setErrorMessage(result.getErrorMessage());
        trace.setStepCount(0);
        trace.setDurationMs(result.getDuration() == null ? 0L : result.getDuration());
        trace.setCreateTime(LocalDateTime.now());

        if (plan != null) {
            trace.setPlanId(plan.getPlanId());
            trace.setGoal(plan.getGoal());
        }

        LlmCallStats stats = context.getLlmCallStats();
        if (stats != null) {
            trace.setModelName(stats.modelNameOrNull());
            trace.setPromptTokens(toInteger(stats.promptTokensOrNull()));
            trace.setCompletionTokens(toInteger(stats.completionTokensOrNull()));
        }

        List<ExecutionStep> steps = buildSteps(traceId, context, plan);
        trace.setStepCount(steps.size());

        traceRepository.insert(trace);
        traceRepository.insertSteps(steps);

        log.info("轨迹已落库: traceId={}, steps={}, success={}, duration={}ms",
                traceId, steps.size(), success, trace.getDurationMs());
    }

    @Override
    public Optional<TraceDetail> find(String traceId) {
        if (!StringUtils.hasText(traceId)) {
            return Optional.empty();
        }
        ExecutionTrace trace = traceRepository.findById(traceId);
        if (trace == null) {
            return Optional.empty();
        }
        return Optional.of(new TraceDetail(trace, traceRepository.findSteps(traceId)));
    }

    @Override
    public List<ExecutionTrace> listByConversation(String conversationId, String userId, int limit) {
        if (!StringUtils.hasText(conversationId)) {
            return List.of();
        }
        return traceRepository.findRecentByConversation(conversationId, userId, limit);
    }

    @Override
    public List<ExecutionTrace> listByChain(String chainId, String userId, int limit) {
        if (!StringUtils.hasText(chainId)) {
            return List.of();
        }
        return traceRepository.findRecentByChain(chainId, userId, limit);
    }

    /**
     * 计划状态优先取计划自身的状态；计划不存在（规划阶段就失败）时按结果推断
     */
    private String resolveStatus(ExecutionPlan plan, boolean success) {
        if (plan != null && plan.getStatus() != null) {
            return plan.getStatus().getCode();
        }
        return success ? PlanStatus.FINISHED.getCode() : PlanStatus.FAILED.getCode();
    }

    private List<ExecutionStep> buildSteps(String traceId, AgentContext context, ExecutionPlan plan) {
        List<ExecutionHistory.HistoryEntry> entries = context.getExecutionHistory() == null
                ? List.of()
                : context.getExecutionHistory().getEntries();
        if (entries.isEmpty()) {
            return List.of();
        }

        List<ExecutionStep> steps = new ArrayList<>(entries.size());
        for (int i = 0; i < entries.size(); i++) {
            ExecutionHistory.HistoryEntry entry = entries.get(i);
            ExecutionStep step = new ExecutionStep();
            step.setTraceId(traceId);
            step.setStepIndex(i);
            step.setStepId(entry.getStepId());
            step.setName(resolveStepName(plan, i));
            step.setAction(entry.getAction());
            step.setToolName(entry.getToolName());
            step.setSelectionReason(entry.getSelectionReason());
            step.setSelectionSource(entry.getSelectionSource());
            step.setInputJson(toJson(entry.getInput()));
            step.setOutputJson(toJson(entry.getOutput()));
            step.setSuccess(entry.isSuccess());
            step.setErrorMessage(entry.getErrorMessage());
            step.setDurationMs(entry.getDuration());
            step.setReflection(entry.getReflection());
            step.setRetryCount(entry.getRetryCount() == null ? 0 : entry.getRetryCount());
            step.setCreateTime(LocalDateTime.now());
            steps.add(step);
        }
        return steps;
    }

    /**
     * 步骤名取自计划；失败的步骤可能没有对应计划项，返回 null 而不是编一个
     */
    private String resolveStepName(ExecutionPlan plan, int index) {
        if (plan == null || plan.getSteps() == null || index >= plan.getSteps().size()) {
            return null;
        }
        PlanStep planStep = plan.getSteps().get(index);
        return planStep == null ? null : planStep.getName();
    }

    /**
     * 序列化任意对象为 JSON；失败时退化为 toString，宁可存个不完美的字符串也不要丢整条轨迹
     */
    private String toJson(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return truncate(objectMapper.writeValueAsString(value));
        } catch (Exception e) {
            log.debug("轨迹入参/出参序列化失败，退化为 toString", e);
            return truncate(String.valueOf(value));
        }
    }

    private String truncate(String text) {
        if (text == null || text.length() <= MAX_JSON_CHARS) {
            return text;
        }
        return text.substring(0, MAX_JSON_CHARS) + TRUNCATED_MARK;
    }

    private Integer toInteger(Long value) {
        if (value == null) {
            return null;
        }
        return value > Integer.MAX_VALUE ? Integer.MAX_VALUE : value.intValue();
    }
}
