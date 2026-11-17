package com.example.miniaagent.planner.support;

import com.example.miniaagent.planner.core.Planner;
import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.model.PlanStatus;
import com.example.miniaagent.planner.model.PlanStep;
import com.example.miniaagent.planner.model.PlanStepStatus;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * 测试用计划夹具
 * <p>
 * 规则 Planner 已移除（ADR-010），但「一个三步计划长什么样」这个数据契约仍然
 * 被管道测试、失败链路测试、生命周期测试反复使用。这些测试关心的是<b>管道如何执行计划</b>，
 * 不是计划怎么来的，所以计划改由本夹具提供。
 * <p>
 * 每个方法都返回<b>新实例</b>：{@code inputMapping} 是可变 Map，
 * 共享同一个对象会让测试之间互相污染（例如某条用例往里 put 了 serverId，
 * 下一条用例就会读到残留值）。
 */
public final class TestPlans {

    private TestPlans() {
    }

    /**
     * 三步计划：查询 → 分析 → 报告（与已删除的规则 Planner 输出等价）
     */
    public static ExecutionPlan threeStep() {
        ExecutionPlan plan = base("服务器指标分析计划", "分析服务器指标并生成报告");
        plan.addStep(step("step-1-query-metric", "获取服务器指标",
                "查询指定服务器的 CPU、内存、磁盘等指标", "QUERY_METRIC", "serverMetrics")
                .addInputMapping("serverId", "$.serverId"));
        plan.addStep(step("step-2-analyze-metric", "分析异常原因",
                "基于指标判断服务器是否异常并给出原因", "ANALYZE_METRIC", "analysisResult")
                .addInputMapping("metrics", "$.serverMetrics"));
        plan.addStep(step("step-3-generate-report", "生成报告",
                "根据指标与分析结论生成文本报告", "GENERATE_REPORT", "report")
                .addInputMapping("metrics", "$.serverMetrics")
                .addInputMapping("analysis", "$.analysisResult"));
        return plan;
    }

    /**
     * 两步计划：查询 → 分析（用户只问「有没有问题」，没要报告）
     */
    public static ExecutionPlan twoStep() {
        ExecutionPlan plan = base("服务器状态检查", "读取指标并判断健康状况");
        plan.addStep(step("step-1-query-metric", "查询指标",
                "查询 CPU、内存、磁盘", "QUERY_METRIC", "serverMetrics")
                .addInputMapping("serverId", "server-001"));
        plan.addStep(step("step-2-analyze-metric", "分析指标",
                "判断是否异常", "ANALYZE_METRIC", "analysisResult")
                .addInputMapping("metrics", "$.serverMetrics"));
        return plan;
    }

    /**
     * 单步计划：只查数据，不做分析
     */
    public static ExecutionPlan singleQuery(String serverId) {
        ExecutionPlan plan = base("查询服务器指标", "读取 " + serverId + " 的指标");
        plan.addStep(step("step-1-query-metric", "查询指标",
                "查询 CPU、内存、磁盘", "QUERY_METRIC", "serverMetrics")
                .addInputMapping("serverId", serverId));
        return plan;
    }

    /**
     * 空计划：模型判定本次不需要工具（ADR-009）
     */
    public static ExecutionPlan empty() {
        return base("直接回答", "回答用户问题，无需读取实时数据");
    }

    /**
     * 固定计划生成器，用于替代真实的 Planner 实现
     */
    public static Planner planner(ExecutionPlan plan) {
        return (agent, context) -> plan;
    }

    private static ExecutionPlan base(String name, String goal) {
        ExecutionPlan plan = new ExecutionPlan();
        plan.setPlanId(UUID.randomUUID().toString());
        plan.setName(name);
        plan.setGoal(goal);
        plan.setStatus(PlanStatus.CREATED);
        plan.setCurrentStep(0);
        plan.setCreateTime(LocalDateTime.now());
        plan.setUpdateTime(LocalDateTime.now());
        return plan;
    }

    private static PlanStep step(String stepId, String name, String description,
                                 String action, String outputKey) {
        PlanStep step = new PlanStep();
        step.setStepId(stepId);
        step.setName(name);
        step.setDescription(description);
        step.setAction(action);
        step.setOutputKey(outputKey);
        step.setStatus(PlanStepStatus.PENDING);
        return step;
    }
}
