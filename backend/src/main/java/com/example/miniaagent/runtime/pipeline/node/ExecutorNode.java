package com.example.miniaagent.runtime.pipeline.node;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.model.PlanStep;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import com.example.miniaagent.runtime.executor.AgentExecutor;
import com.example.miniaagent.runtime.pipeline.PipelineNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Executor 节点
 * <p>
 * Pipeline 中的执行节点，负责执行 Agent 逻辑。
 * <p>
 * 当前实现：
 * - 如果上下文中有 ExecutionPlan，按照计划步骤执行
 * - 如果没有 ExecutionPlan，执行默认逻辑
 * <p>
 * 符合 AP-007: 一个 Node 只负责一种能力
 * 符合 AP-008: Node 之间禁止直接调用
 * 符合 AP-009: Node 可插拔
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ExecutorNode implements PipelineNode {

    private final AgentExecutor agentExecutor;

    @Override
    public RuntimeResult execute(Agent agent, AgentContext context, RuntimeResult result) {
        log.info("========== ExecutorNode Started ==========");
        
        ExecutionPlan plan = context.getExecutionPlan();
        
        if (plan != null) {
            log.info("Found ExecutionPlan: {} steps", plan.getStepCount());
            result = executeByPlan(agent, context, result, plan);
        } else {
            log.info("No ExecutionPlan found, executing default logic");
            result = agentExecutor.execute(agent, context, result);
        }
        
        log.info("========== ExecutorNode Finished ==========");
        return result;
    }

    private RuntimeResult executeByPlan(Agent agent, AgentContext context, RuntimeResult result, ExecutionPlan plan) {
        for (PlanStep step : plan.getSteps()) {
            log.info("Executing step: {} [{}]", step.getName(), step.getStepType());
            
            try {
                result = executeStep(agent, context, result, step);
            } catch (Exception e) {
                log.error("Error executing step: {}", step.getName(), e);
                if (Boolean.TRUE.equals(step.getCritical())) {
                    throw e;
                }
            }
            
            log.info("Step {} completed", step.getName());
        }
        
        return result;
    }

    private RuntimeResult executeStep(Agent agent, AgentContext context, RuntimeResult result, PlanStep step) {
        switch (step.getStepType()) {
            case "ANALYZE":
                log.info("Analyzing user input: {}", context.getUserInput());
                context.setVariable("analysis", "分析完成: " + context.getUserInput());
                break;
            case "EXECUTE":
                result = agentExecutor.execute(agent, context, result);
                break;
            case "RESULT":
                log.info("Preparing result...");
                break;
            default:
                log.warn("Unknown step type: {}, skipping", step.getStepType());
        }
        
        return result;
    }

    @Override
    public String getName() {
        return "ExecutorNode";
    }
}