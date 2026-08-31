package com.example.miniaagent.planner.core;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.model.PlanStatus;
import com.example.miniaagent.planner.model.PlanStep;
import com.example.miniaagent.planner.model.PlanStepStatus;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * DefaultPlanner 单元测试
 * <p>
 * 覆盖：三步"服务器指标分析"计划、action / inputMapping / outputKey 数据契约。
 */
class DefaultPlannerTest {

    private final DefaultPlanner planner = new DefaultPlanner();

    private Agent buildAgent() {
        Agent agent = new Agent();
        agent.setId(1L);
        agent.setName("服务器监控Agent");
        agent.setDescription("分析服务器异常");
        return agent;
    }

    private AgentContext buildContext() {
        AgentContext context = new AgentContext();
        context.setConversationId("conv-1");
        context.setUserInput("分析服务器CPU异常");
        return context;
    }

    @Test
    void generatePlan_createsThreeMetricAnalysisSteps() {
        ExecutionPlan plan = planner.generatePlan(buildAgent(), buildContext());

        assertEquals(PlanStatus.CREATED, plan.getStatus());
        assertEquals(0, plan.getCurrentStep());
        assertNotNull(plan.getPlanId());
        assertEquals(3, plan.getStepCount());

        List<PlanStep> steps = plan.getSteps();
        assertEquals("QUERY_METRIC", steps.get(0).getAction());
        assertEquals("ANALYZE_METRIC", steps.get(1).getAction());
        assertEquals("GENERATE_REPORT", steps.get(2).getAction());
    }

    @Test
    void generatePlan_wiresDataContract() {
        ExecutionPlan plan = planner.generatePlan(buildAgent(), buildContext());
        List<PlanStep> steps = plan.getSteps();

        // Step1: 无输入依赖，输出 serverMetrics
        PlanStep step1 = steps.get(0);
        assertEquals("serverMetrics", step1.getOutputKey());
        assertEquals(PlanStepStatus.PENDING, step1.getStatus());

        // Step2: 从 $.serverMetrics 读取，输出 analysisResult
        PlanStep step2 = steps.get(1);
        assertEquals("$.serverMetrics", step2.getInputMapping().get("metrics"));
        assertEquals("analysisResult", step2.getOutputKey());

        // Step3: 依赖两个键，输出 report
        PlanStep step3 = steps.get(2);
        assertEquals("$.serverMetrics", step3.getInputMapping().get("metrics"));
        assertEquals("$.analysisResult", step3.getInputMapping().get("analysis"));
        assertEquals("report", step3.getOutputKey());
    }

    @Test
    void generatePlan_reflectsUserInputInGoal() {
        ExecutionPlan plan = planner.generatePlan(buildAgent(), buildContext());

        assertTrue(plan.getGoal().contains("分析服务器CPU异常"));
    }
}
