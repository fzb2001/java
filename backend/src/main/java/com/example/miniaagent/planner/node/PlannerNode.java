package com.example.miniaagent.planner.node;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.planner.core.Planner;
import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import com.example.miniaagent.runtime.pipeline.PipelineNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Planner 节点
 * <p>
 * Pipeline 中的规划器节点（@Order(1)，先于 ExecutorNode 执行），负责调用 Planner 生成执行计划。
 * Planner 只负责生成 ExecutionPlan，不负责执行。
 * <p>
 * 符合 AP-013: Planner 永远返回 ExecutionPlan
 * 符合 AP-014: Planner 不调用 Tool
 * 符合 AP-015: Planner 不依赖 LLM
 */
@Slf4j
@Component
@Order(1)
@RequiredArgsConstructor
public class PlannerNode implements PipelineNode {

    private final Planner planner;

    @Override
    public RuntimeResult execute(Agent agent, AgentContext context, RuntimeResult result) {
        log.info("========== PlannerNode Started ==========");
        
        ExecutionPlan plan = planner.generatePlan(agent, context);
        
        context.setExecutionPlan(plan);
        
        result.setPlan(plan);
        
        log.info("ExecutionPlan stored in context, steps: {}", plan.getStepCount());
        
        log.info("========== PlannerNode Finished ==========");
        return result;
    }

    @Override
    public String getName() {
        return "PlannerNode";
    }
}