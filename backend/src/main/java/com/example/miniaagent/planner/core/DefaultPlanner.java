package com.example.miniaagent.planner.core;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.model.PlanStep;
import com.example.miniaagent.planner.model.PlanType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Planner 默认实现
 * <p>
 * 当前实现简单的分步计划：
 * 1. 分析用户输入
 * 2. 生成执行步骤
 * 3. 返回 ExecutionPlan
 * <p>
 * 后续可扩展：
 * - 基于 LLM 的智能规划
 * - 递归规划
 * - 并行规划
 * - 条件规划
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
        plan.setName("默认执行计划");
        plan.setDescription("基于用户输入生成的默认执行计划");
        plan.setPlanType(PlanType.STEP_BY_STEP);
        

        PlanStep analyzeStep = createStep("analyze", "分析用户意图", "ANALYZE", true);
        plan.addStep(analyzeStep);

        PlanStep executeStep = createStep("execute", "执行 Agent 逻辑", "EXECUTE", true);
        executeStep.setPreStepId("analyze");
        plan.addStep(executeStep);

        PlanStep resultStep = createStep("result", "返回执行结果", "RESULT", false);
        resultStep.setPreStepId("execute");
        plan.addStep(resultStep);

        log.info("Plan generated: {} steps", plan.getStepCount());
        plan.getSteps().forEach(step -> 
            log.info("  - Step: {} [{}]", step.getName(), step.getStepType())
        );

        log.info("========== Planner Finished ==========");
        return plan;
    }

    @Override
    public String getName() {
        return "DefaultPlanner";
    }

    private PlanStep createStep(String id, String name, String stepType, Boolean critical) {
        PlanStep step = new PlanStep();
        step.setId(id);
        step.setName(name);
        step.setDescription("步骤：" + name);
        step.setStepType(stepType);
        step.setCritical(critical);
        step.setRetryCount(0);
        step.setTimeout(30000L);
        step.setParameters(new HashMap<>());
        return step;
    }
}