package com.example.miniaagent.runtime.core;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.common.enums.State;
import com.example.miniaagent.event.DefaultEventBus;
import com.example.miniaagent.planner.support.TestPlans;
import com.example.miniaagent.planner.model.PlanStatus;
import com.example.miniaagent.planner.node.PlannerNode;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import com.example.miniaagent.runtime.core.lifecycle.DefaultRuntimeLifecycle;
import com.example.miniaagent.runtime.core.lifecycle.LifecycleStage;
import com.example.miniaagent.runtime.executor.AgentExecutor;
import com.example.miniaagent.runtime.pipeline.DefaultPipeline;
import com.example.miniaagent.runtime.pipeline.node.ExecutorNode;
import com.example.miniaagent.tool.DefaultToolRegistry;
import com.example.miniaagent.tool.RuleToolSelector;
import com.example.miniaagent.tool.demo.AnalyzeMetricTool;
import com.example.miniaagent.tool.demo.GenerateReportTool;
import com.example.miniaagent.tool.demo.QueryMetricTool;
import com.example.miniaagent.tool.model.Capability;
import com.example.miniaagent.tool.model.CapabilityMetadata;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * DefaultAgentRuntime 端到端回归测试（手工装配真实链路，不启动 Spring / DB）
 * <p>
 * 覆盖失败协议贯通性：Pipeline 计划模式 Fail-Fast 不抛异常，Runtime 必须走 failed() 收尾，
 * 不能由 finish() 覆盖成成功，同时保证：
 * - result.success == false 且 errorMessage 保留
 * - context.lifecycleStage == FAILED、context.state == FAILED
 * - plan.status == FAILED
 * - 上游 agentId / traceId 不丢失
 */
class DefaultAgentRuntimeFailureTest {

    @Test
    void planFailure_propagatesToRuntimeAndContext() {
        // 空 ToolRegistry：计划第一步无法解析到 Tool，触发 Fail-Fast
        DefaultAgentRuntime runtime = assemble(new DefaultToolRegistry());

        Agent agent = agent();
        AgentContext context = context();

        RuntimeResult result = runtime.execute(agent, context);

        assertFalse(result.getSuccess(), "失败执行不得被 finish() 覆盖为成功");
        assertNotNull(result.getErrorMessage());
        assertTrue(result.getErrorMessage().contains("No executable tool"));
        assertEquals(PlanStatus.FAILED, result.getPlan().getStatus(), "plan.status 应为 FAILED");

        // 四套状态必须一致
        assertEquals(LifecycleStage.FAILED, context.getLifecycleStage());
        assertEquals(State.FAILED, context.getState());

        // 上游元数据不得丢失
        assertEquals(1L, result.getAgentId());
        assertEquals("trace-e2e", result.getTraceId());
        assertEquals("conv-e2e", result.getConversationId());
    }

    @Test
    void planSuccess_finishesLifecycle() {
        DefaultToolRegistry registry = new DefaultToolRegistry();
        Capability metricAnalysis = new Capability();
        metricAnalysis.setMetadata(CapabilityMetadata.builder()
                .capabilityId("metric-analysis")
                .name("服务器指标分析")
                .description("查询服务器运行指标、分析异常原因并生成文本报告")
                .type("METRIC_ANALYSIS")
                .build());
        metricAnalysis
                .addTool(new QueryMetricTool())
                .addTool(new AnalyzeMetricTool())
                .addTool(new GenerateReportTool());
        registry.registerCapability(metricAnalysis);

        DefaultAgentRuntime runtime = assemble(registry);
        AgentContext context = context();

        RuntimeResult result = runtime.execute(agent(), context);

        assertTrue(result.getSuccess());
        assertEquals(PlanStatus.FINISHED, result.getPlan().getStatus());
        assertEquals(LifecycleStage.FINISHED, context.getLifecycleStage());
        assertEquals(State.FINISHED, context.getState());
        assertNotNull(result.getData());
    }

    private DefaultAgentRuntime assemble(DefaultToolRegistry registry) {
        DefaultEventBus eventBus = new DefaultEventBus();
        RuleToolSelector toolSelector = new RuleToolSelector();

        // ExecutorNode 仅通过该 Pipeline 调用 executePlan()，节点列表为空不影响链路
        DefaultPipeline planExecutor = new DefaultPipeline(List.of(), registry, toolSelector, eventBus);
        ExecutorNode executorNode = new ExecutorNode(new AgentExecutor(), planExecutor);
        PlannerNode plannerNode = new PlannerNode(TestPlans.planner(TestPlans.threeStep()));

        DefaultPipeline pipeline = new DefaultPipeline(
                List.of(plannerNode, executorNode), registry, toolSelector, eventBus);

        return new DefaultAgentRuntime(new DefaultRuntimeLifecycle(pipeline));
    }

    private Agent agent() {
        Agent agent = new Agent();
        agent.setId(1L);
        agent.setName("服务器监控Agent");
        return agent;
    }

    private AgentContext context() {
        AgentContext context = new AgentContext();
        context.setConversationId("conv-e2e");
        context.setUserInput("分析服务器CPU异常");
        context.setTraceId("trace-e2e");
        context.setAgentId(1L);
        context.setState(State.CREATED);
        return context;
    }
}
