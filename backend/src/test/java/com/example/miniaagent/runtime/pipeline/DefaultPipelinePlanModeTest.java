package com.example.miniaagent.runtime.pipeline;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.agent.domain.ExecutionHistory;
import com.example.miniaagent.event.DefaultEventBus;
import com.example.miniaagent.event.ExecutionPlanCompletedEvent;
import com.example.miniaagent.event.PlanStepCompletedEvent;
import com.example.miniaagent.event.PlanStepStartedEvent;
import com.example.miniaagent.planner.core.DefaultPlanner;
import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.model.PlanStatus;
import com.example.miniaagent.planner.model.PlanStep;
import com.example.miniaagent.planner.model.PlanStepStatus;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import com.example.miniaagent.tool.DefaultToolRegistry;
import com.example.miniaagent.tool.RuleToolSelector;
import com.example.miniaagent.tool.demo.AnalyzeMetricTool;
import com.example.miniaagent.tool.demo.GenerateReportTool;
import com.example.miniaagent.tool.demo.QueryMetricTool;
import com.example.miniaagent.tool.model.Capability;
import com.example.miniaagent.tool.model.CapabilityMetadata;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * DefaultPipeline 计划模式（executePlan）单元测试
 * <p>
 * 手动装配（不启动 Spring / DB），验证：
 * - 三步"服务器指标分析"链路端到端成功（两阶段 Capability → Tool 解析）
 * - RuntimeData / ExecutionHistory / 事件发布
 * - Fail-Fast 失败路径
 */
class DefaultPipelinePlanModeTest {

    private DefaultPipeline pipeline;
    private DefaultEventBus eventBus;
    private AgentContext context;

    @BeforeEach
    void setUp() {
        // 手工注册"服务器指标分析"能力域（ADR-006 开发人员注册）
        DefaultToolRegistry toolRegistry = new DefaultToolRegistry();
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
        toolRegistry.registerCapability(metricAnalysis);

        eventBus = new DefaultEventBus();
        // V1 规则选择器（LLM 选择器的占位）
        RuleToolSelector toolSelector = new RuleToolSelector();

        // 节点模式与本测试无关，传入空节点列表
        pipeline = new DefaultPipeline(List.of(), toolRegistry, toolSelector, eventBus);

        context = new AgentContext();
        context.setConversationId("conv-1");
        context.setUserInput("分析服务器CPU异常");
        context.setTraceId("trace-1");
        context.setAgentId(1L);
    }

    @Test
    void executePlan_runsMetricAnalysisEndToEnd() {
        ExecutionPlan plan = new DefaultPlanner().generatePlan(contextAgent(), context);

        RuntimeResult result = new RuntimeResult();
        result.setAgentId(1L);
        result.setConversationId(context.getConversationId());
        result.setTraceId(context.getTraceId());
        result = pipeline.executePlan(contextAgent(), context, plan, result);

        // 计划与结果状态
        assertTrue(result.getSuccess(), "result.success 应为 true");
        assertEquals(PlanStatus.FINISHED, plan.getStatus());
        for (PlanStep step : plan.getSteps()) {
            assertEquals(PlanStepStatus.SUCCESS, step.getStatus(), "步骤应全部 SUCCESS: " + step.getName());
        }

        // P0-2 契约：上游 result 元数据不得因 executePlan 而丢失
        assertEquals(1L, result.getAgentId());
        assertEquals(context.getConversationId(), result.getConversationId());
        assertEquals(context.getTraceId(), result.getTraceId());

        // RuntimeData 数据契约
        assertNotNull(context.getRuntimeData().get("serverMetrics"));
        assertNotNull(context.getRuntimeData().get("analysisResult"));
        Object report = context.getRuntimeData().get("report");
        assertNotNull(report);
        assertTrue(String.valueOf(report).contains("服务器指标分析报告"));
        assertTrue(String.valueOf(report).contains("CRITICAL"), "默认 server-001 应判定为 CRITICAL");

        // plan.result 与 result.data 为最终报告
        assertEquals(report, plan.getResult());
        assertEquals(report, result.getData());

        // ExecutionHistory 记录 3 条
        ExecutionHistory history = context.getExecutionHistory();
        assertEquals(3, history.size());
        assertTrue(history.getEntries().stream().allMatch(e -> e.isSuccess()));
    }

    @Test
    void executePlan_publishesEvents() {
        AtomicInteger started = new AtomicInteger();
        AtomicInteger completed = new AtomicInteger();
        AtomicInteger planCompleted = new AtomicInteger();
        eventBus.subscribe(PlanStepStartedEvent.class, e -> started.incrementAndGet());
        eventBus.subscribe(PlanStepCompletedEvent.class, e -> completed.incrementAndGet());
        eventBus.subscribe(ExecutionPlanCompletedEvent.class, e -> planCompleted.incrementAndGet());

        ExecutionPlan plan = new DefaultPlanner().generatePlan(contextAgent(), context);
        pipeline.executePlan(contextAgent(), context, plan, new RuntimeResult());

        assertEquals(3, started.get(), "应发布 3 次 PlanStepStartedEvent");
        assertEquals(3, completed.get(), "应发布 3 次 PlanStepCompletedEvent");
        assertEquals(1, planCompleted.get(), "应发布 1 次 ExecutionPlanCompletedEvent");
    }

    @Test
    void executePlan_failsFastOnUnknownAction() {
        // 构造一个无对应 Capability/Tool 的计划
        ExecutionPlan plan = new DefaultPlanner().generatePlan(contextAgent(), context);
        plan.getSteps().get(1).setAction("NONEXISTENT_TOOL");

        RuntimeResult result = new RuntimeResult();
        result.setAgentId(1L);
        result.setConversationId(context.getConversationId());
        result = pipeline.executePlan(contextAgent(), context, plan, result);

        assertFalse(result.getSuccess());
        assertEquals(PlanStatus.FAILED, plan.getStatus());
        assertEquals(PlanStepStatus.FAILED, plan.getSteps().get(1).getStatus());
        assertNotNull(plan.getSteps().get(1).getErrorMessage());
        assertTrue(plan.getSteps().get(1).getErrorMessage().contains("No executable tool"));
        // Fail-Fast：Step3 未执行
        assertEquals(PlanStepStatus.PENDING, plan.getSteps().get(2).getStatus());
        // 失败也发布事件与历史：Step1 成功 + Step2 失败 = 2 条
        assertEquals(2, context.getExecutionHistory().size());
        assertFalse(context.getExecutionHistory().getLastEntry().isSuccess());
        assertNull(result.getData());
        // 失败路径同样保留上游元数据
        assertEquals(1L, result.getAgentId());
        assertEquals(context.getConversationId(), result.getConversationId());
    }

    /**
     * inputMapping 写字面量时应原样传给 Tool
     * <p>
     * 对应真实缺陷：模型输出 "serverId":"server-003"，旧实现按 JsonPath 解析得到 null，
     * 工具退回默认 server-001，用户指定的目标被静默丢弃。
     */
    @Test
    void executePlan_literalInput_passesValueThrough() {
        ExecutionPlan plan = new DefaultPlanner().generatePlan(contextAgent(), context);
        plan.getSteps().get(0).getInputMapping().put("serverId", "server-003");

        RuntimeResult result = pipeline.executePlan(contextAgent(), context, plan, new RuntimeResult());

        assertTrue(result.getSuccess(), "字面量入参不应导致执行失败");
        String report = String.valueOf(context.getRuntimeData().get("report"));
        assertTrue(report.contains("server-003"), "报告应反映字面量指定的服务器");
        assertTrue(report.contains("WARNING"), "server-003 内存 88% 应判定为 WARNING");
    }

    @Test
    void executePlan_emptyPlan_finishesWithoutIndexOutOfBounds() {        // B-08: 空计划不应触发 steps.get(-1)
        ExecutionPlan plan = new ExecutionPlan();
        plan.setPlanId("empty-plan");
        plan.setGoal("无步骤计划");

        RuntimeResult result = new RuntimeResult();
        result.setAgentId(1L);
        result.setConversationId(context.getConversationId());
        result.setTraceId(context.getTraceId());

        result = pipeline.executePlan(contextAgent(), context, plan, result);

        assertTrue(result.getSuccess(), "空计划应直接成功完成");
        assertEquals(PlanStatus.FINISHED, plan.getStatus());
        assertNull(result.getData());
        assertEquals(1L, result.getAgentId());
        assertEquals(context.getTraceId(), result.getTraceId());
    }

    private Agent contextAgent() {
        Agent agent = new Agent();
        agent.setId(1L);
        agent.setName("服务器监控Agent");
        return agent;
    }
}
