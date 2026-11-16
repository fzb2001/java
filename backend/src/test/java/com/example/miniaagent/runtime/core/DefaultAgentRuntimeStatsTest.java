package com.example.miniaagent.runtime.core;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.llm.LlmResponse;
import com.example.miniaagent.llm.LlmUsage;
import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.model.PlanStep;
import com.example.miniaagent.planner.model.PlanStepStatus;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import com.example.miniaagent.runtime.core.lifecycle.LifecycleStage;
import com.example.miniaagent.runtime.core.lifecycle.RuntimeLifecycle;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Runtime 统计回填单测
 * <p>
 * tokenUsage / modelName / toolCalls 三个字段此前一直是 null（全仓无赋值），
 * 这里固定住新的回填口径：
 * - token 跨多次 LLM 调用累加
 * - modelName 取最后一次成功调用的模型
 * - toolCalls 只计成功的步骤
 * - 没有拿到 usage 时保持 null，不伪造 0
 */
class DefaultAgentRuntimeStatsTest {

    @Test
    void backfillsAccumulatedTokensModelNameAndToolCalls() {
        List<LlmResponse> responses = List.of(
                response("model-a", 10, 20),
                response("model-b", 40, 50));
        DefaultAgentRuntime runtime = new DefaultAgentRuntime(
                new StubLifecycle(responses, plan(PlanStepStatus.SUCCESS, PlanStepStatus.SUCCESS, PlanStepStatus.FAILED)));

        RuntimeResult result = runtime.execute(agent(), new AgentContext());

        assertEquals(120L, result.getTokenUsage(), "10+20+40+50");
        assertEquals("model-b", result.getModelName(), "取最后一次成功调用的模型");
        assertEquals(2, result.getToolCalls(), "只计成功步骤");
    }

    @Test
    void noUsage_keepsTokenUsageNull() {
        List<LlmResponse> responses = List.of(
                LlmResponse.builder().content("ok").model("model-x").build());
        DefaultAgentRuntime runtime = new DefaultAgentRuntime(
                new StubLifecycle(responses, plan(PlanStepStatus.SUCCESS)));

        RuntimeResult result = runtime.execute(agent(), new AgentContext());

        assertNull(result.getTokenUsage(), "端点不返回 usage 时不能伪造成 0");
        assertEquals("model-x", result.getModelName());
    }

    @Test
    void noLlmCall_leavesEverythingNull() {
        DefaultAgentRuntime runtime = new DefaultAgentRuntime(new StubLifecycle(List.of(), null));

        RuntimeResult result = runtime.execute(agent(), new AgentContext());

        assertNull(result.getTokenUsage());
        assertNull(result.getModelName());
        assertNull(result.getToolCalls(), "没有计划时无法统计步骤数");
    }

    // ================= 装配辅助 =================

    private LlmResponse response(String model, int promptTokens, int completionTokens) {
        return LlmResponse.builder()
                .content("ok")
                .model(model)
                .usage(LlmUsage.builder()
                        .promptTokens(promptTokens)
                        .completionTokens(completionTokens)
                        .totalTokens(promptTokens + completionTokens)
                        .build())
                .build();
    }

    private ExecutionPlan plan(PlanStepStatus... statuses) {
        ExecutionPlan plan = new ExecutionPlan();
        plan.setPlanId("plan-1");
        List<PlanStep> steps = new ArrayList<>();
        for (int i = 0; i < statuses.length; i++) {
            PlanStep step = new PlanStep();
            step.setStepId("step-" + i);
            step.setAction("ACTION_" + i);
            step.setStatus(statuses[i]);
            steps.add(step);
        }
        plan.setSteps(steps);
        return plan;
    }

    private Agent agent() {
        Agent agent = new Agent();
        agent.setId(1L);
        agent.setName("测试 Agent");
        return agent;
    }

    /**
     * 只保留「记录统计 + 给结果」的最小生命周期
     */
    private static class StubLifecycle implements RuntimeLifecycle {

        private final List<LlmResponse> responses;
        private final ExecutionPlan plan;

        private StubLifecycle(List<LlmResponse> responses, ExecutionPlan plan) {
            this.responses = responses;
            this.plan = plan;
        }

        @Override
        public RuntimeResult start(Agent agent, AgentContext context, RuntimeResult result) {
            return result;
        }

        @Override
        public RuntimeResult execute(Agent agent, AgentContext context, RuntimeResult result) {
            responses.forEach(context.getLlmCallStats()::record);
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
}
