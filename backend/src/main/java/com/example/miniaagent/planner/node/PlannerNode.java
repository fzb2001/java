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
 * 符合 AP-009: Planner 负责规划，不负责执行（因此不调用 Tool）
 * 符合 AP-021: Tool 调用必须经过管理层
 * 符合 AP-020: LLM 不是系统核心控制器（LlmPlanner 只产出计划，执行仍由 Pipeline 控制）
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

        // 进度回调只做播报，任何异常都不能影响执行
        try {
            context.getProgressListener().onPlanReady(plan);
        } catch (Exception e) {
            log.warn("计划进度回调失败，已忽略: {}", e.getMessage());
        }
        
        log.info("ExecutionPlan stored in context, steps: {}", plan.getStepCount());
        
        log.info("========== PlannerNode Finished ==========");
        return result;
    }

    @Override
    public String getName() {
        return "PlannerNode";
    }
}