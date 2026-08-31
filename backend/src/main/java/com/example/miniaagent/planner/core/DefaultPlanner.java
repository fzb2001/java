package com.example.miniaagent.planner.core;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.model.PlanStatus;
import com.example.miniaagent.planner.model.PlanStep;
import com.example.miniaagent.planner.model.PlanStepStatus;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Planner 默认实现（Rule Planner）
 * <p>
 * V1 使用固定规则生成"服务器指标分析"三步计划（与 Tool 层能力对应）：
 * 1. QUERY_METRIC   —— 获取服务器指标，结果存入 RuntimeData.serverMetrics
 * 2. ANALYZE_METRIC —— 分析指标，读取 $.serverMetrics，结果存入 RuntimeData.analysisResult
 * 3. GENERATE_REPORT—— 生成报告，读取 $.serverMetrics / $.analysisResult，结果存入 RuntimeData.report
 * <p>
 * 每个步骤带 action（对应 ToolRegistry 中的能力标识）、inputMapping（JsonPath 数据契约）、
 * outputKey（结果存储键），使 Pipeline 计划模式（executePlan）可以真正执行。
 * <p>
 * 符合 ADR-001: 需要 Planner 将用户请求转换为 ExecutionPlan
 * 符合 ADR-002: Planner 负责 What，不负责执行
 * 符合 ADR-003: 返回 ExecutionPlan 作为统一执行说明书
 * 符合 ADR-004: Planner 不依赖 Tool（只输出 action 标识，不持有 Tool 实例）
 * 符合 ADR-005: Planner 可演进（Rule、LLM、Hybrid）
 */
@Slf4j
@Component
public class DefaultPlanner implements Planner {

    @Override
    public ExecutionPlan generatePlan(Agent agent, AgentContext context) {
        log.info("========== Planner Started ==========");
        log.info("Agent: {}", agent.getName());
        log.info("UserInput: {}", context.getUserInput());

        ExecutionPlan plan = new ExecutionPlan();
        plan.setPlanId(UUID.randomUUID().toString());
        plan.setName("服务器指标分析计划");
        plan.setGoal("分析服务器指标并生成报告: " + context.getUserInput());
        plan.setStatus(PlanStatus.CREATED);
        plan.setCurrentStep(0);
        plan.setCreateTime(LocalDateTime.now());
        plan.setUpdateTime(LocalDateTime.now());

        // Step 1: 获取服务器指标
        PlanStep queryStep = new PlanStep();
        queryStep.setStepId("step-1-query-metric");
        queryStep.setName("获取服务器指标");
        queryStep.setDescription("查询指定服务器的 CPU、内存、磁盘等指标");
        queryStep.setAction("QUERY_METRIC");
        queryStep.addInputMapping("serverId", "$.serverId"); // 可选：从 RuntimeData 取 serverId
        queryStep.setOutputKey("serverMetrics");
        queryStep.setStatus(PlanStepStatus.PENDING);
        plan.addStep(queryStep);

        // Step 2: 分析异常原因
        PlanStep analyzeStep = new PlanStep();
        analyzeStep.setStepId("step-2-analyze-metric");
        analyzeStep.setName("分析异常原因");
        analyzeStep.setDescription("基于指标判断服务器是否异常并给出原因");
        analyzeStep.setAction("ANALYZE_METRIC");
        analyzeStep.addInputMapping("metrics", "$.serverMetrics"); // 读取上一步输出
        analyzeStep.setOutputKey("analysisResult");
        analyzeStep.setStatus(PlanStepStatus.PENDING);
        plan.addStep(analyzeStep);

        // Step 3: 生成报告
        PlanStep reportStep = new PlanStep();
        reportStep.setStepId("step-3-generate-report");
        reportStep.setName("生成报告");
        reportStep.setDescription("根据指标与分析结论生成文本报告");
        reportStep.setAction("GENERATE_REPORT");
        reportStep.addInputMapping("metrics", "$.serverMetrics");
        reportStep.addInputMapping("analysis", "$.analysisResult");
        reportStep.setOutputKey("report");
        reportStep.setStatus(PlanStepStatus.PENDING);
        plan.addStep(reportStep);

        log.info("Plan generated: {} steps", plan.getStepCount());
        plan.getSteps().forEach(step ->
                log.info("  - Step: {} [{}] -> {}", step.getName(), step.getAction(), step.getDescription())
        );

        log.info("========== Planner Finished ==========");
        return plan;
    }

    @Override
    public String getName() {
        return "DefaultPlanner";
    }
}
