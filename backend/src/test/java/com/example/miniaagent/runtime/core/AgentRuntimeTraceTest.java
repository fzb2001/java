package com.example.miniaagent.runtime.core;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.llm.LlmResponse;
import com.example.miniaagent.llm.LlmUsage;
import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.model.PlanStatus;
import com.example.miniaagent.planner.model.PlanStep;
import com.example.miniaagent.planner.model.PlanStepStatus;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import com.example.miniaagent.runtime.core.lifecycle.LifecycleStage;
import com.example.miniaagent.runtime.core.lifecycle.RuntimeLifecycle;
import com.example.miniaagent.trace.domain.ExecutionTrace;
import com.example.miniaagent.trace.domain.TraceDetail;
import com.example.miniaagent.trace.service.TraceService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Runtime 收口落库轨迹
 * <p>
 * 两个契约：
 * 1. persist 必须在 LLM 统计回填之后调用，否则轨迹里的 model / token 永远为空
 * 2. 落库失败不能把成功的请求判成失败
 */
class AgentRuntimeTraceTest {

    @Test
    void execute_persistsTraceAfterStatsBackfilled() {
        CapturingTraceService traceService = new CapturingTraceService();
        DefaultAgentRuntime runtime = new DefaultAgentRuntime(new StubLifecycle(), traceService);
        AgentContext context = new AgentContext();
        context.setTraceId("t-1");

        RuntimeResult result = runtime.execute(agent(), context);

        assertTrue(result.getSuccess());
        assertEquals(1, traceService.persistCalls);
        assertNotNull(traceService.persistedResult, "落库时必须带上结果");
        assertEquals(90L, traceService.persistedResult.getTokenUsage(), "token 应已回填");
        assertEquals("model-x", traceService.persistedResult.getModelName());
        assertEquals(1, traceService.persistedResult.getToolCalls());
    }

    @Test
    void execute_traceFailure_doesNotFailRequest() {
        TraceService failing = new ThrowingTraceService();
        DefaultAgentRuntime runtime = new DefaultAgentRuntime(new StubLifecycle(), failing);
        AgentContext context = new AgentContext();
        context.setTraceId("t-2");

        RuntimeResult result = runtime.execute(agent(), context);

        assertTrue(result.getSuccess(), "轨迹是旁路能力，落库失败不应影响请求结果");
    }

    private Agent agent() {
        Agent agent = new Agent();
        agent.setId(1L);
        agent.setName("测试 Agent");
        return agent;
    }

    /**
     * 最小生命周期：累计一次 LLM 统计 + 一个成功步骤 + FINISHED 计划
     */
    private static class StubLifecycle implements RuntimeLifecycle {

        @Override
        public RuntimeResult start(Agent agent, AgentContext context, RuntimeResult result) {
            return result;
        }

        @Override
        public RuntimeResult execute(Agent agent, AgentContext context, RuntimeResult result) {
            context.getLlmCallStats().record(LlmResponse.builder()
                    .content("ok")
                    .model("model-x")
                    .usage(LlmUsage.builder().promptTokens(40).completionTokens(50).totalTokens(90).build())
                    .build());

            PlanStep step = new PlanStep();
            step.setStepId("s1");
            step.setAction("QUERY_METRIC");
            step.setStatus(PlanStepStatus.SUCCESS);
            ExecutionPlan plan = new ExecutionPlan();
            plan.setPlanId("plan-1");
            plan.setStatus(PlanStatus.FINISHED);
            plan.addStep(step);

            result.setPlan(plan);
            result.setSuccess(true);
            return result;
        }

        @Override
        public RuntimeResult finish(Agent agent, AgentContext context, RuntimeResult result) {
            return result;
        }

        @Override
        public RuntimeResult failed(Agent agent, AgentContext context, RuntimeResult result, Exception e) {
            result.setSuccess(false);
            result.setErrorMessage(e.getMessage());
            return result;
        }

        @Override
        public LifecycleStage getCurrentStage(AgentContext context) {
            return LifecycleStage.FINISHED;
        }
    }

    private static class CapturingTraceService implements TraceService {

        private int persistCalls;
        private RuntimeResult persistedResult;

        @Override
        public void persist(AgentContext context, RuntimeResult result) {
            persistCalls++;
            persistedResult = result;
        }

        @Override
        public Optional<TraceDetail> find(String traceId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<ExecutionTrace> listByConversation(String conversationId, String userId, int limit) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<ExecutionTrace> listByChain(String chainId, String userId, int limit) {
            throw new UnsupportedOperationException();
        }
    }

    private static class ThrowingTraceService implements TraceService {

        @Override
        public void persist(AgentContext context, RuntimeResult result) {
            throw new IllegalStateException("db down");
        }

        @Override
        public Optional<TraceDetail> find(String traceId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<ExecutionTrace> listByConversation(String conversationId, String userId, int limit) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<ExecutionTrace> listByChain(String chainId, String userId, int limit) {
            throw new UnsupportedOperationException();
        }
    }
}
