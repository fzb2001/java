package com.example.miniaagent.runtime.pipeline;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.event.DefaultEventBus;
import com.example.miniaagent.event.EventBus;
import com.example.miniaagent.event.ExecutionPlanCompletedEvent;
import com.example.miniaagent.event.PlanStepCompletedEvent;
import com.example.miniaagent.event.PlanStepStartedEvent;
import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.model.PlanStatus;
import com.example.miniaagent.planner.model.PlanStep;
import com.example.miniaagent.planner.model.PlanStepStatus;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import com.example.miniaagent.tool.Tool;
import com.example.miniaagent.tool.ToolRegistry;
import com.example.miniaagent.tool.ToolSelector;
import com.example.miniaagent.tool.model.CapabilityMetadata;
import com.example.miniaagent.tool.model.ToolMetadata;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Pipeline 默认实现
 * <p>
 * Pipeline 是 Agent Runtime 中负责执行 ExecutionPlan 的核心模块。
 * <p>
 * V1 阶段采用 Fail-Fast 策略：
 * - 当某个 PlanStep 执行抛出异常时，立即捕获异常
 * - 将当前 Step 状态标记为 FAILED，记录 errorMessage
 * - 将 ExecutionPlan 整体状态标记为 FAILED
 * - 停止后续所有 Step 的执行，返回错误信息给上层 Runtime
 * <p>
 * 核心执行流程：
 * 1. 获取当前待执行的 Step
 * 2. 准备输入参数（从 RuntimeData 中按 inputMapping 提取）
 * 3. 查找 Tool 并执行
 * 4. 将结果存入 RuntimeData（使用 outputKey）
 * 5. 更新 Step 状态为 SUCCESS，推进 currentStep 索引
 * <p>
 * 符合 ADR-007: Pipeline V1 执行失败策略（Fail-Fast）
 */
@Slf4j
@Component
public class DefaultPipeline implements Pipeline {

    private final List<PipelineNode> nodes;
    private final ToolRegistry toolRegistry;
    private final ToolSelector toolSelector;
    private final EventBus eventBus;

    @Autowired
    public DefaultPipeline(List<PipelineNode> nodes, ToolRegistry toolRegistry,
                           ToolSelector toolSelector, EventBus eventBus) {
        this.nodes = nodes;
        this.toolRegistry = toolRegistry;
        this.toolSelector = toolSelector;
        this.eventBus = eventBus;
    }

    @PostConstruct
    public void init() {
        log.info("========== Pipeline Initialized ==========");
        log.info("Total nodes: {}", nodes.size());
        nodes.forEach(node -> log.info("Registered node: {}", node.getName()));
        log.info("========== Pipeline Ready ==========");
    }

    @Override
    public Pipeline addNode(PipelineNode node) {
        log.info("Adding node to pipeline: {}", node.getName());
        nodes.add(node);
        return this;
    }

    @Override
    public List<PipelineNode> getNodes() {
        return nodes;
    }

    @Override
    public RuntimeResult execute(Agent agent, AgentContext context, RuntimeResult result) {
        log.info("========== Pipeline Started (Node Mode) ==========");
        log.info("Total nodes: {}", nodes.size());

        for (int i = 0; i < nodes.size(); i++) {
            PipelineNode node = nodes.get(i);
            log.info("Executing node [{}/{}]: {}", i + 1, nodes.size(), node.getName());

            try {
                result = node.execute(agent, context, result);
            } catch (Exception e) {
                log.error("Error executing node: {}", node.getName(), e);
                throw e;
            }

            log.info("Node {} completed", node.getName());
        }

        log.info("========== Pipeline Finished (Node Mode) ==========");
        return result;
    }

    @Override
    public RuntimeResult executePlan(Agent agent, AgentContext context, ExecutionPlan plan) {
        log.info("========== Pipeline Started (Plan Mode) ==========");
        log.info("Plan ID: {}, Goal: {}", plan.getPlanId(), plan.getGoal());
        log.info("Total steps: {}", plan.getStepCount());

        long startTime = System.currentTimeMillis();
        RuntimeResult result = new RuntimeResult();
        result.setStartTime(startTime);
        result.setPlan(plan);

        try {
            // 1. 初始化：设置为 RUNNING
            plan.setStatus(PlanStatus.RUNNING);
            plan.setCurrentStep(0);
            plan.touch();

            int stepCount = plan.getStepCount();
            // 使用 while 循环 + currentStep 推进，符合文档 §7 契约：
            // 完成后显式 currentStep + 1，而非 for 循环预先设索引
            while (plan.getCurrentStep() != null && plan.getCurrentStep() < stepCount) {

                // 2. 获取当前待执行的 Step（文档 §7 约定：通过 getCurrentStepObj() 获取）
                PlanStep currentStep = plan.getCurrentStepObj();
                if (currentStep == null) {
                    throw new RuntimeException("Unable to get current step, index: " + plan.getCurrentStep());
                }

                plan.setStatus(PlanStatus.STEP_EXECUTING);
                plan.touch();

                log.info("Executing step [{}/{}]: {} ({})", plan.getCurrentStep() + 1, stepCount,
                        currentStep.getName(), currentStep.getAction());

                long stepStartTime = System.currentTimeMillis();
                currentStep.setStatus(PlanStepStatus.RUNNING);

                publishPlanStepStartedEvent(plan, currentStep, context.getTraceId());

                try {
                    // 3. 准备输入参数（从 RuntimeData 中按 inputMapping 提取）- 文档 §7
                    Map<String, Object> toolInput = prepareInput(currentStep, context);

                    // 4. 两阶段解析 Tool 并执行（ADR-003：先选 Capability，再选 Tool）
                    String action = currentStep.getAction();
                    Tool tool = resolveToolForStep(action, context);
                    if (tool == null) {
                        throw new RuntimeException("No executable tool for action: " + action);
                    }

                    Object rawResult = tool.execute(toolInput);

                    // 5. 将结果存入 RuntimeData（使用 outputKey）- 文档 §7
                    if (currentStep.getOutputKey() != null && !currentStep.getOutputKey().isEmpty()) {
                        context.getRuntimeData().put(currentStep.getOutputKey(), rawResult);
                    }

                    currentStep.setResult(rawResult);
                    currentStep.setStatus(PlanStepStatus.SUCCESS);

                    // 6. 更新 Step 状态为 SUCCESS，推进 currentStep 索引 - 文档 §7
                    plan.setCurrentStep(plan.getCurrentStep() + 1);
                    plan.touch();

                    long stepDuration = System.currentTimeMillis() - stepStartTime;
                    log.info("Step {} completed successfully in {}ms", currentStep.getName(), stepDuration);

                    publishPlanStepCompletedEvent(plan, currentStep, true, rawResult, null, stepDuration, context.getTraceId());

                    context.getExecutionHistory().addEntry(
                            currentStep.getStepId(),
                            currentStep.getAction(),
                            tool.getClass().getSimpleName(),
                            toolInput,
                            rawResult,
                            true,
                            null,
                            stepDuration
                    );

                } catch (Exception e) {
                    log.error("Error executing step: {}", currentStep.getName(), e);

                    currentStep.setStatus(PlanStepStatus.FAILED);
                    currentStep.setErrorMessage(e.getMessage());

                    long stepDuration = System.currentTimeMillis() - stepStartTime;

                    publishPlanStepCompletedEvent(plan, currentStep, false, null, e.getMessage(), stepDuration, context.getTraceId());

                    context.getExecutionHistory().addEntry(
                            currentStep.getStepId(),
                            currentStep.getAction(),
                            currentStep.getAction(),
                            null,
                            null,
                            false,
                            e.getMessage(),
                            stepDuration
                    );

                    // Fail-Fast：Step 失败 -> Plan FAILED -> 停止
                    plan.setStatus(PlanStatus.FAILED);
                    plan.touch();
                    result.setSuccess(false);
                    result.setErrorMessage(e.getMessage());
                    long totalDuration = System.currentTimeMillis() - startTime;
                    result.setDuration(totalDuration);
                    result.setEndTime(System.currentTimeMillis());

                    publishExecutionPlanCompletedEvent(plan, false, null, e.getMessage(), totalDuration, context.getTraceId());

                    log.info("========== Pipeline Finished with Error ==========");
                    return result;
                }
            }

            // 所有步骤执行完成
            plan.setStatus(PlanStatus.FINISHED);
            // 将最后一步的输出（如最终报告）写入 plan.result，使 RuntimeResult.data 有意义
            PlanStep lastStep = plan.getSteps().get(stepCount - 1);
            if (lastStep != null && lastStep.getOutputKey() != null && !lastStep.getOutputKey().isEmpty()) {
                plan.setResult(context.getRuntimeData().get(lastStep.getOutputKey()));
            }
            plan.touch();
            result.setSuccess(true);
            result.setMessage("Execution completed successfully");
            result.setData(plan.getResult());

            long totalDuration = System.currentTimeMillis() - startTime;
            result.setDuration(totalDuration);
            result.setEndTime(System.currentTimeMillis());

            publishExecutionPlanCompletedEvent(plan, true, plan.getResult(), null, totalDuration, context.getTraceId());

            log.info("========== Pipeline Finished Successfully ==========");
            log.info("Total duration: {}ms", totalDuration);

        } catch (Exception e) {
            log.error("Error executing plan: {}", plan.getPlanId(), e);
            plan.setStatus(PlanStatus.FAILED);
            plan.touch();
            result.setSuccess(false);
            result.setErrorMessage(e.getMessage());
        }

        return result;
    }

    private Map<String, Object> prepareInput(PlanStep step, AgentContext context) {
        Map<String, Object> toolInput = new HashMap<>();
        if (step.getInputMapping() != null && !step.getInputMapping().isEmpty()) {
            for (Map.Entry<String, String> entry : step.getInputMapping().entrySet()) {
                String paramName = entry.getKey();
                String jsonPath = entry.getValue();
                Object value = context.getRuntimeData().getByPath(jsonPath);
                toolInput.put(paramName, value);
            }
        }
        return toolInput;
    }

    /**
     * 两阶段解析 Tool（ADR-003 / ADR-004 / ADR-005）
     * <p>
     * 1. ToolRegistry.matchCapabilities(action) —— 能力匹配，得到候选 Capability Metadata
     * 2. ToolSelector.selectCapability —— 决策层选择 Capability
     * 3. ToolRegistry.getToolMetadata(capabilityId, action) —— 候选 Tool Metadata
     * 4. ToolSelector.selectTool —— 决策层选择 Tool
     * 5. ToolRegistry.resolveTool —— 定位 Tool 实例，交回 Pipeline 执行
     * <p>
     * 决策层只接收 Metadata，不接触 Tool Java 实例；Tool Registry 不负责决策。
     *
     * @param action  能力单元标识
     * @param context Agent 运行上下文
     * @return 可执行的 Tool 实例；任一步骤无候选/选择失败返回 null
     */
    private Tool resolveToolForStep(String action, AgentContext context) {
        // 阶段一：Action → 候选 Capability（Registry 能力匹配）
        List<CapabilityMetadata> capCandidates = toolRegistry.matchCapabilities(action);
        if (capCandidates.isEmpty()) {
            log.warn("No capability matches action: {}", action);
            return null;
        }
        String capabilityId = toolSelector.selectCapability(action, capCandidates, context);
        if (capabilityId == null) {
            return null;
        }

        // 阶段二：Capability 内 → 候选 Tool（Registry 提供 Metadata，决策层选择）
        List<ToolMetadata> toolCandidates = toolRegistry.getToolMetadata(capabilityId, action);
        if (toolCandidates.isEmpty()) {
            log.warn("No tool for action: {} in capability: {}", action, capabilityId);
            return null;
        }
        String toolId = toolSelector.selectTool(action, capabilityId, toolCandidates, context);
        if (toolId == null) {
            return null;
        }

        // Registry 定位 Tool 实例，交回 Pipeline 执行（ADR-005）
        return toolRegistry.resolveTool(capabilityId, toolId);
    }

    private void publishPlanStepStartedEvent(ExecutionPlan plan, PlanStep step, String traceId) {
        try {
            eventBus.publish(new PlanStepStartedEvent(plan.getPlanId(), step, traceId));
        } catch (Exception e) {
            log.warn("Failed to publish PlanStepStartedEvent", e);
        }
    }

    private void publishPlanStepCompletedEvent(ExecutionPlan plan, PlanStep step, boolean success,
                                               Object result, String errorMessage, long duration, String traceId) {
        try {
            eventBus.publish(new PlanStepCompletedEvent(plan.getPlanId(), step, success, result, errorMessage, duration, traceId));
        } catch (Exception e) {
            log.warn("Failed to publish PlanStepCompletedEvent", e);
        }
    }

    private void publishExecutionPlanCompletedEvent(ExecutionPlan plan, boolean success, Object result,
                                                    String errorMessage, long duration, String traceId) {
        try {
            eventBus.publish(new ExecutionPlanCompletedEvent(plan, success, result, errorMessage, duration, traceId));
        } catch (Exception e) {
            log.warn("Failed to publish ExecutionPlanCompletedEvent", e);
        }
    }
}