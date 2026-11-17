package com.example.miniaagent.runtime.progress;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.event.DefaultEventBus;
import com.example.miniaagent.planner.support.TestPlans;
import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.model.PlanStep;
import com.example.miniaagent.planner.node.PlannerNode;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import com.example.miniaagent.runtime.pipeline.DefaultPipeline;
import com.example.miniaagent.runtime.pipeline.node.ExecutorNode;
import com.example.miniaagent.runtime.executor.AgentExecutor;
import com.example.miniaagent.tool.DefaultToolRegistry;
import com.example.miniaagent.tool.RuleToolSelector;
import com.example.miniaagent.tool.demo.AnalyzeMetricTool;
import com.example.miniaagent.tool.demo.GenerateReportTool;
import com.example.miniaagent.tool.demo.QueryMetricTool;
import com.example.miniaagent.tool.model.Capability;
import com.example.miniaagent.tool.model.CapabilityMetadata;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 执行进度监听器单测
 * <p>
 * 两条硬约束：
 * 1. 顺序与次数正确（计划 → 每步 RUNNING/SUCCESS）
 * 2. 监听器抛异常不能影响执行——这是 SSE 客户端断开时的真实场景
 */
class ExecutionProgressListenerTest {

    @Test
    void pipeline_reportsPlanAndEveryStep() {
        RecordingListener listener = new RecordingListener();
        AgentContext context = context(listener);

        RuntimeResult result = pipeline().execute(agent(), context, new RuntimeResult());

        assertTrue(Boolean.TRUE.equals(result.getSuccess()), "链路应执行成功");
        assertEquals("plan", listener.events.get(0), "计划应该先于步骤上报");
        assertEquals(List.of(
                "step:0:RUNNING", "step:0:SUCCESS",
                "step:1:RUNNING", "step:1:SUCCESS",
                "step:2:RUNNING", "step:2:SUCCESS"), listener.events.subList(1, listener.events.size()));
        assertEquals(3, listener.finished.size());
        assertTrue(listener.finished.stream().allMatch(Boolean::booleanValue));
    }

    @Test
    void throwingListener_doesNotBreakExecution() {
        // 模拟 SSE 客户端已断开：监听器内部抛异常
        ExecutionProgressListener broken = new ExecutionProgressListener() {
            @Override
            public void onPlanReady(ExecutionPlan plan) {
                throw new IllegalStateException("客户端已断开");
            }

            @Override
            public void onStepStarted(PlanStep step, int index, int total) {
                throw new IllegalStateException("客户端已断开");
            }

            @Override
            public void onStepFinished(PlanStep step, boolean success, long durationMs) {
                throw new IllegalStateException("客户端已断开");
            }
        };

        RuntimeResult result = pipeline().execute(agent(), context(broken), new RuntimeResult());

        assertTrue(Boolean.TRUE.equals(result.getSuccess()), "监听器异常不能把执行变成失败");
        assertEquals(3, result.getPlan().getSteps().size());
    }

    @Test
    void nullListener_fallsBackToNoop() {
        AgentContext context = context(null);

        RuntimeResult result = pipeline().execute(agent(), context, new RuntimeResult());

        assertTrue(Boolean.TRUE.equals(result.getSuccess()));
        assertEquals(ExecutionProgressListener.NOOP, context.getProgressListener());
    }

    // ================= 装配辅助 =================

    private DefaultPipeline pipeline() {
        DefaultToolRegistry registry = new DefaultToolRegistry();
        Capability capability = new Capability();
        capability.setMetadata(CapabilityMetadata.builder()
                .capabilityId("metric-analysis")
                .name("服务器指标分析")
                .description("查询、分析并生成报告")
                .type("METRIC_ANALYSIS")
                .build());
        capability
                .addTool(new QueryMetricTool())
                .addTool(new AnalyzeMetricTool())
                .addTool(new GenerateReportTool());
        registry.registerCapability(capability);

        RuleToolSelector selector = new RuleToolSelector();
        DefaultEventBus eventBus = new DefaultEventBus();
        DefaultPipeline planExecutor = new DefaultPipeline(List.of(), registry, selector, eventBus);
        ExecutorNode executorNode = new ExecutorNode(new AgentExecutor(), planExecutor);
        PlannerNode plannerNode = new PlannerNode(TestPlans.planner(TestPlans.threeStep()));
        return new DefaultPipeline(List.of(plannerNode, executorNode), registry, selector, eventBus);
    }

    private Agent agent() {
        Agent agent = new Agent();
        agent.setId(1L);
        agent.setName("测试 Agent");
        return agent;
    }

    private AgentContext context(ExecutionProgressListener listener) {
        AgentContext context = new AgentContext();
        context.setConversationId("conv-1");
        context.setUserInput("分析服务器 CPU 异常");
        context.setTraceId("trace-1");
        context.setAgentId(1L);
        context.setProgressListener(listener);
        return context;
    }

    /**
     * 按调用顺序记录事件
     */
    private static class RecordingListener implements ExecutionProgressListener {

        private final List<String> events = new ArrayList<>();
        private final List<Boolean> finished = new ArrayList<>();
        private int currentIndex = -1;

        @Override
        public void onPlanReady(ExecutionPlan plan) {
            events.add("plan");
        }

        @Override
        public void onStepStarted(PlanStep step, int index, int total) {
            assertEquals(3, total, "步骤总数应等于计划步数");
            currentIndex = index;
            events.add("step:" + index + ":RUNNING");
        }

        @Override
        public void onStepFinished(PlanStep step, boolean success, long durationMs) {
            events.add("step:" + currentIndex + ":" + (success ? "SUCCESS" : "FAILED"));
            finished.add(success);
        }
    }
}
