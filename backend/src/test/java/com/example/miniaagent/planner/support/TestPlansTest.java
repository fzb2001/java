package com.example.miniaagent.planner.support;

import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.model.PlanStep;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;

/**
 * 夹具自身的数据契约
 * <p>
 * 规则 Planner 删除后，这套三步计划成为管道测试、失败链路测试、生命周期测试共同依赖的地基。
 * 如果它的形状悄悄变了（顺序、outputKey、inputMapping 引用），那些测试可能仍然"通过"，
 * 但测的东西已经不是原来那件事了。所以这里把关键契约钉住。
 */
class TestPlansTest {

    @Test
    void threeStep_keepsActionOrderAndOutputKeyChain() {
        ExecutionPlan plan = TestPlans.threeStep();

        assertEquals(3, plan.getStepCount());
        assertEquals("QUERY_METRIC", plan.getSteps().get(0).getAction());
        assertEquals("ANALYZE_METRIC", plan.getSteps().get(1).getAction());
        assertEquals("GENERATE_REPORT", plan.getSteps().get(2).getAction());

        // outputKey 链是下游 inputMapping 的引用目标，断了会让工具拿到 null
        assertEquals("serverMetrics", plan.getSteps().get(0).getOutputKey());
        assertEquals("analysisResult", plan.getSteps().get(1).getOutputKey());
        assertEquals("report", plan.getSteps().get(2).getOutputKey());
    }

    @Test
    void threeStep_downstreamStepsReferenceUpstreamOutput() {
        ExecutionPlan plan = TestPlans.threeStep();

        PlanStep analyze = plan.getSteps().get(1);
        PlanStep report = plan.getSteps().get(2);

        assertEquals("$.serverMetrics", analyze.getInputMapping().get("metrics"));
        assertEquals("$.serverMetrics", report.getInputMapping().get("metrics"));
        assertEquals("$.analysisResult", report.getInputMapping().get("analysis"));
    }

    /**
     * 每一步必须是独立实例：inputMapping 是可变 Map，
     * 共享会让某条用例 put 进去的值泄漏到下一条用例
     */
    @Test
    void everyCall_returnsIndependentInstance() {
        ExecutionPlan first = TestPlans.threeStep();
        ExecutionPlan second = TestPlans.threeStep();

        assertNotSame(first, second);
        first.getSteps().get(0).getInputMapping().put("serverId", "server-999");
        assertEquals("$.serverId", second.getSteps().get(0).getInputMapping().get("serverId"),
                "两个实例的 inputMapping 必须互不影响，否则用例之间会串数据");
    }

    @Test
    void empty_hasNoSteps() {
        assertEquals(0, TestPlans.empty().getStepCount());
    }
}
