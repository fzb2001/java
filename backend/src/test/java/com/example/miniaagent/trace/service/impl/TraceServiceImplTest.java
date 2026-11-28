package com.example.miniaagent.trace.service.impl;

import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.llm.LlmResponse;
import com.example.miniaagent.llm.LlmUsage;
import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.model.PlanStatus;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import com.example.miniaagent.trace.domain.ExecutionStep;
import com.example.miniaagent.trace.domain.ExecutionTrace;
import com.example.miniaagent.trace.domain.repository.TraceRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 轨迹落库与查询
 * <p>
 * 覆盖：汇总行与步骤的字段映射、幂等、无 traceId 跳过、规划期失败（无计划）、
 * 超长出参截断、查询不存在返回空。
 */
class TraceServiceImplTest {

    private TraceRepository repository;
    private TraceServiceImpl service;
    private AgentContext context;
    private RuntimeResult result;

    @BeforeEach
    void setUp() {
        repository = mock(TraceRepository.class);
        service = new TraceServiceImpl(repository, new ObjectMapper());

        context = new AgentContext();
        context.setTraceId("trace-1");
        context.setConversationId("conv-1");
        context.setChainId("chain-1");
        context.setAgentId(7L);
        context.setUserInput("查一下 server-003 的负载");

        ExecutionPlan plan = new ExecutionPlan();
        plan.setPlanId("plan-1");
        plan.setGoal("排查 server-003 负载");
        plan.setStatus(PlanStatus.FINISHED);

        result = new RuntimeResult();
        result.setSuccess(true);
        result.setDuration(1860L);
        result.setPlan(plan);
    }

    @Test
    @SuppressWarnings("unchecked")
    void persist_writesTraceAndSteps() {
        context.getExecutionHistory().addEntry("s1", "QUERY_METRIC", "QueryMetricTool",
                Map.of("serverId", "server-003"), Map.of("cpu", 95), true, null, 120,
                "候选唯一", "single");
        context.getExecutionHistory().addEntry("s2", "ANALYZE_METRIC", "AnalyzeMetricTool",
                null, "负载偏高", false, "timeout", 600);
        context.getLlmCallStats().record(LlmResponse.builder()
                .model("model-x")
                .usage(LlmUsage.builder().promptTokens(10).completionTokens(20).totalTokens(30).build())
                .build());

        service.persist(context, result);

        ArgumentCaptor<ExecutionTrace> traceCaptor = ArgumentCaptor.forClass(ExecutionTrace.class);
        verify(repository).insert(traceCaptor.capture());
        ExecutionTrace trace = traceCaptor.getValue();
        assertEquals("trace-1", trace.getTraceId());
        assertEquals("conv-1", trace.getConversationId());
        assertEquals("chain-1", trace.getChainId(), "协作链 ID 必须落库，否则多条 trace 串不起来");
        assertEquals(7L, trace.getAgentId());
        assertEquals("plan-1", trace.getPlanId());
        assertEquals("finished", trace.getStatus());
        assertTrue(trace.getSuccess());
        assertEquals(2, trace.getStepCount());
        assertEquals(1860L, trace.getDurationMs());
        assertEquals("model-x", trace.getModelName());
        assertEquals(10, trace.getPromptTokens());

        ArgumentCaptor<List<ExecutionStep>> stepsCaptor = ArgumentCaptor.forClass(List.class);
        verify(repository).insertSteps(stepsCaptor.capture());
        List<ExecutionStep> steps = stepsCaptor.getValue();
        assertEquals(2, steps.size());

        ExecutionStep first = steps.get(0);
        assertEquals(0, first.getStepIndex());
        assertEquals("QUERY_METRIC", first.getAction());
        assertEquals("QueryMetricTool", first.getToolName());
        assertEquals("single", first.getSelectionSource());
        assertEquals("候选唯一", first.getSelectionReason());
        assertTrue(first.getSuccess());
        assertTrue(first.getInputJson().contains("server-003"));
        assertEquals(120L, first.getDurationMs());

        ExecutionStep second = steps.get(1);
        assertEquals(1, second.getStepIndex());
        assertFalse(second.getSuccess());
        assertEquals("timeout", second.getErrorMessage());
        assertNull(second.getInputJson());
    }

    @Test
    void persist_existingTrace_skips() {
        when(repository.exists("trace-1")).thenReturn(true);

        service.persist(context, result);

        verify(repository, never()).insert(any());
        verify(repository, never()).insertSteps(anyList());
    }

    @Test
    void persist_blankTraceId_skips() {
        context.setTraceId(" ");

        service.persist(context, result);

        verifyNoInteractions(repository);
    }

    /**
     * 规划阶段失败时没有计划，也不能把 success 写成 true 或丢掉错误原因
     */
    @Test
    void persist_failureBeforePlan_recordsFailedTrace() {
        result.setSuccess(false);
        result.setErrorMessage("LLM 不可用");
        result.setPlan(null);

        service.persist(context, result);

        ArgumentCaptor<ExecutionTrace> traceCaptor = ArgumentCaptor.forClass(ExecutionTrace.class);
        verify(repository).insert(traceCaptor.capture());
        ExecutionTrace trace = traceCaptor.getValue();
        assertEquals("failed", trace.getStatus());
        assertFalse(trace.getSuccess());
        assertEquals("LLM 不可用", trace.getErrorMessage());
        assertEquals(0, trace.getStepCount());
        assertNull(trace.getPlanId());
    }

    /**
     * 报告类出参可能上万字，必须截断，否则单行会膨胀到 MB 级
     */
    @Test
    @SuppressWarnings("unchecked")
    void persist_truncatesHugeOutput() {
        String huge = "x".repeat(20_000);
        context.getExecutionHistory().addEntry("s1", "GENERATE_REPORT", "GenerateReportTool",
                null, huge, true, null, 10);

        service.persist(context, result);

        ArgumentCaptor<List<ExecutionStep>> stepsCaptor = ArgumentCaptor.forClass(List.class);
        verify(repository).insertSteps(stepsCaptor.capture());
        String output = stepsCaptor.getValue().get(0).getOutputJson();
        assertTrue(output.endsWith("(truncated)"));
        assertTrue(output.length() < 20_000);
    }

    @Test
    void find_missing_returnsEmpty() {
        when(repository.findById(anyString())).thenReturn(null);

        assertTrue(service.find("nope").isEmpty());
    }

    @Test
    void find_returnsTraceWithSteps() {
        ExecutionTrace trace = new ExecutionTrace();
        trace.setTraceId("trace-1");
        ExecutionStep step = new ExecutionStep();
        step.setStepIndex(0);
        when(repository.findById("trace-1")).thenReturn(trace);
        when(repository.findSteps("trace-1")).thenReturn(List.of(step));

        var detail = service.find("trace-1").orElseThrow();

        assertEquals("trace-1", detail.trace().getTraceId());
        assertEquals(1, detail.steps().size());
    }

    @Test
    void listByConversation_blank_returnsEmpty() {
        assertTrue(service.listByConversation("", "1", 20).isEmpty());
        verifyNoInteractions(repository);
    }
}
