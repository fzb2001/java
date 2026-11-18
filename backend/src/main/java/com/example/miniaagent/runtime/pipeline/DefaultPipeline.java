package com.example.miniaagent.runtime.pipeline;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.event.EventBus;
import com.example.miniaagent.event.ExecutionPlanCompletedEvent;
import com.example.miniaagent.event.PlanStepCompletedEvent;
import com.example.miniaagent.event.PlanStepStartedEvent;
import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.model.PlanStatus;
import com.example.miniaagent.planner.model.PlanStep;
import com.example.miniaagent.planner.model.PlanStepStatus;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import com.example.miniaagent.runtime.progress.ExecutionProgressListener;
import com.example.miniaagent.tool.Tool;
import com.example.miniaagent.tool.ToolRegistry;
import com.example.miniaagent.tool.ToolSelection;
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
import java.util.function.Consumer;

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
 * 执行失败策略为 Fail-Fast，设计说明见 docs/design/pipeline.md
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
        // 节点在构造期确定（由 Spring 注入），运行期不允许增删，避免并发修改单例状态
        this.nodes = List.copyOf(nodes);
        this.toolRegistry = toolRegistry;
        this.toolSelector = toolSelector;
        this.eventBus = eventBus;
    }

    @PostConstruct
    public void init() {
        log.info("========== Pipeline 初始化 ==========");
        log.info("节点总数: {}", nodes.size());
        nodes.forEach(node -> log.info("注册节点: {}", node.getName()));
        log.info("========== Pipeline 就绪 ==========");
    }

    @Override
    public List<PipelineNode> getNodes() {
        return nodes;
    }

    @Override
    public RuntimeResult execute(Agent agent, AgentContext context, RuntimeResult result) {
        log.info("========== Pipeline 开始执行（节点模式） ==========");
        log.info("节点总数: {}", nodes.size());

        for (int i = 0; i < nodes.size(); i++) {
            PipelineNode node = nodes.get(i);
            log.info("执行节点 [{}/{}]: {}", i + 1, nodes.size(), node.getName());

            try {
                result = node.execute(agent, context, result);
            } catch (Exception e) {
                log.error("执行节点失败: {}", node.getName(), e);
                throw e;
            }

            log.info("节点执行完成: {}", node.getName());
        }

        log.info("========== Pipeline 执行结束（节点模式） ==========");
        return result;
    }

    @Override
    public RuntimeResult executePlan(Agent agent, AgentContext context, ExecutionPlan plan, RuntimeResult result) {
        log.info("========== Pipeline 开始执行（计划模式） ==========");
        log.info("计划 ID: {}，目标: {}", plan.getPlanId(), plan.getGoal());
        log.info("步骤总数: {}", plan.getStepCount());

        // 复用上游传入的 result（只 mutate 不 replace），保留 agentId / conversationId / traceId
        long startTime = System.currentTimeMillis();
        if (result.getStartTime() == null) {
            result.setStartTime(startTime);
        }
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

                log.info("执行步骤 [{}/{}]: {} ({})", plan.getCurrentStep() + 1, stepCount,
                        currentStep.getName(), currentStep.getAction());

                long stepStartTime = System.currentTimeMillis();
                currentStep.setStatus(PlanStepStatus.RUNNING);

                // 第 172 行会自增 currentStep，这里先记住下标供进度回调使用
                int stepIndex = plan.getCurrentStep();

                publishPlanStepStartedEvent(plan, currentStep, context.getTraceId());
                notifyQuietly(context, listener -> listener.onStepStarted(currentStep, stepIndex, stepCount));

                Tool tool = null;
                try {
                    // 3. 准备输入参数（从 RuntimeData 中按 inputMapping 提取）- 文档 §7
                    Map<String, Object> toolInput = prepareInput(currentStep, context);

                    // 4. 两阶段解析 Tool 并执行（ADR-005：先选 Capability，再选 Tool）
                    String action = currentStep.getAction();
                    ResolvedTool resolved = resolveToolForStep(action, context);
                    if (resolved == null) {
                        throw new RuntimeException("No executable tool for action: " + action);
                    }
                    tool = resolved.tool();
                    log.info("步骤 {} 选择工具: {}（来源={}，理由={}）",
                            currentStep.getName(), resolved.selection().toolId(),
                            resolved.selection().source(), resolved.selection().reason());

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
                    log.info("步骤 {} 执行成功，耗时 {}ms", currentStep.getName(), stepDuration);

                    publishPlanStepCompletedEvent(plan, currentStep, true, rawResult, null, stepDuration, context.getTraceId());
                    notifyQuietly(context, listener -> listener.onStepFinished(currentStep, true, stepDuration));

                    context.getExecutionHistory().addEntry(
                            currentStep.getStepId(),
                            currentStep.getAction(),
                            tool.getClass().getSimpleName(),
                            toolInput,
                            rawResult,
                            true,
                            null,
                            stepDuration,
                            resolved.selection().reason(),
                            resolved.selection().source()
                    );

                } catch (Exception e) {
                    log.error("步骤执行失败: {}", currentStep.getName(), e);

                    currentStep.setStatus(PlanStepStatus.FAILED);
                    currentStep.setErrorMessage(e.getMessage());

                    long stepDuration = System.currentTimeMillis() - stepStartTime;

                    publishPlanStepCompletedEvent(plan, currentStep, false, null, e.getMessage(), stepDuration, context.getTraceId());
                    notifyQuietly(context, listener -> listener.onStepFinished(currentStep, false, stepDuration));

                    context.getExecutionHistory().addEntry(
                            currentStep.getStepId(),
                            currentStep.getAction(),
                            // 失败可能发生在工具解析之前，此时没有工具名，退回 action 但保持与成功分支同口径
                            tool != null ? tool.getClass().getSimpleName() : currentStep.getAction(),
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

                    log.warn("========== Pipeline 执行失败 ==========");
                    return result;
                }
            }

            // 所有步骤执行完成
            plan.setStatus(PlanStatus.FINISHED);
            // 将最后一步的输出（如最终报告）写入 plan.result，使 RuntimeResult.data 有意义
            // B-08: 空计划（stepCount == 0）没有 lastStep，直接完成，避免 get(-1) 越界
            if (stepCount > 0) {
                PlanStep lastStep = plan.getSteps().get(stepCount - 1);
                if (lastStep != null && lastStep.getOutputKey() != null && !lastStep.getOutputKey().isEmpty()) {
                    plan.setResult(context.getRuntimeData().get(lastStep.getOutputKey()));
                }
            }
            plan.touch();
            result.setSuccess(true);
            result.setMessage("Execution completed successfully");
            result.setData(plan.getResult());

            long totalDuration = System.currentTimeMillis() - startTime;
            result.setDuration(totalDuration);
            result.setEndTime(System.currentTimeMillis());

            publishExecutionPlanCompletedEvent(plan, true, plan.getResult(), null, totalDuration, context.getTraceId());

            log.info("========== Pipeline 执行成功 ==========");
            log.info("总耗时: {}ms", totalDuration);

        } catch (Exception e) {
            log.error("计划执行失败: {}", plan.getPlanId(), e);
            plan.setStatus(PlanStatus.FAILED);
            plan.touch();
            result.setSuccess(false);
            result.setErrorMessage(e.getMessage());
            // 这里失败在步骤循环之外（如拿不到当前步骤），不会走进步骤内的时间统计；
            // 不补耗时会让轨迹与日志出现「有 startTime 没有 duration」的空档。
            result.setDuration(System.currentTimeMillis() - startTime);
            result.setEndTime(System.currentTimeMillis());
        }

        return result;
    }

    /**
     * 准备 Tool 入参
     * <p>
     * inputMapping 的取值支持两种写法（由 PlanResponseParser 校验合法性）：
     * - 以 $ 开头：JsonPath，从 RuntimeData 取上游步骤结果，如 "$.serverMetrics"
     * - 其他：字面量，原样传给 Tool，如 "server-001"
     * <p>
     * 字面量支持解决了"用户明确指定了服务器却传不进去"的问题：
     * 早期只认 JsonPath，模型写 "serverId":"server-001" 会被解析成 null，
     * 工具退回默认值，用户指定的目标被静默丢弃。
     */
    private Map<String, Object> prepareInput(PlanStep step, AgentContext context) {
        Map<String, Object> toolInput = new HashMap<>();
        if (step.getInputMapping() != null && !step.getInputMapping().isEmpty()) {
            for (Map.Entry<String, String> entry : step.getInputMapping().entrySet()) {
                String paramName = entry.getKey();
                String mapping = entry.getValue();
                Object value = isJsonPath(mapping)
                        ? context.getRuntimeData().getByPath(mapping.trim())
                        : mapping;
                // 引用解析不到必须留痕：曾经出现模型写 $.serverId（上一轮结果不在本次数据里），
                // 工具拿 null 后悄悄退回默认服务器，属于"能跑但结果错"
                if (isJsonPath(mapping) && value == null) {
                    log.warn("步骤 {} 的参数 {} 引用 {} 在本次执行中不存在，将传入 null（工具可能使用默认值）",
                            step.getStepId(), paramName, mapping.trim());
                }
                toolInput.put(paramName, value);
            }
        }
        return toolInput;
    }

    private boolean isJsonPath(String mapping) {
        return mapping != null && mapping.trim().startsWith("$");
    }

    /**
     * 两阶段解析 Tool（ADR-005）
     * <p>
     * 1. ToolRegistry.matchCapabilities(action) —— 能力匹配，得到候选 Capability Metadata
     * 2. ToolSelector.selectCapability —— 决策层选择 Capability
     * 3. ToolRegistry.getToolMetadata(capabilityId, action) —— 候选 Tool Metadata
     * 4. ToolSelector.selectTool —— 决策层选择 Tool（返回 toolId + 理由 + 来源）
     * 5. ToolRegistry.resolveTool —— 定位 Tool 实例，交回 Pipeline 执行
     * <p>
     * 决策层只接收 Metadata，不接触 Tool Java 实例；Tool Registry 不负责决策。
     *
     * @param action  能力单元标识
     * @param context Agent 运行上下文
     * @return 可执行的 Tool 实例；任一步骤无候选/选择失败返回 null
     */
    private ResolvedTool resolveToolForStep(String action, AgentContext context) {
        // 阶段一：Action → 候选 Capability（Registry 能力匹配）
        List<CapabilityMetadata> capCandidates = toolRegistry.matchCapabilities(action);
        if (capCandidates.isEmpty()) {
            log.warn("没有匹配的能力: {}", action);
            return null;
        }
        String capabilityId = toolSelector.selectCapability(action, capCandidates, context);
        if (capabilityId == null) {
            return null;
        }

        // 阶段二：Capability 内 → 候选 Tool（Registry 提供 Metadata，决策层选择）
        List<ToolMetadata> toolCandidates = toolRegistry.getToolMetadata(capabilityId, action);
        if (toolCandidates.isEmpty()) {
            log.warn("能力 {} 下没有可执行工具: {}", capabilityId, action);
            return null;
        }
        ToolSelection selection = toolSelector.selectTool(action, capabilityId, toolCandidates, context);
        if (selection == null || selection.toolId() == null || selection.toolId().isBlank()) {
            return null;
        }

        // Registry 定位 Tool 实例，交回 Pipeline 执行（ADR-005）
        Tool tool = toolRegistry.resolveTool(capabilityId, selection.toolId());
        if (tool == null) {
            log.warn("工具定位失败: capability={}, tool={}", capabilityId, selection.toolId());
            return null;
        }
        return new ResolvedTool(tool, selection);
    }

    /**
     * 步骤解析结果：Tool 实例 + 选择依据（供执行历史记录）
     */
    private record ResolvedTool(Tool tool, ToolSelection selection) {
    }

    private void publishPlanStepStartedEvent(ExecutionPlan plan, PlanStep step, String traceId) {
        try {
            eventBus.publish(new PlanStepStartedEvent(plan.getPlanId(), step, traceId));
        } catch (Exception e) {
            log.warn("发布 PlanStepStartedEvent 失败", e);
        }
    }

    private void publishPlanStepCompletedEvent(ExecutionPlan plan, PlanStep step, boolean success,
                                               Object result, String errorMessage, long duration, String traceId) {
        try {
            eventBus.publish(new PlanStepCompletedEvent(plan.getPlanId(), step, success, result, errorMessage, duration, traceId));
        } catch (Exception e) {
            log.warn("发布 PlanStepCompletedEvent 失败", e);
        }
    }

    private void publishExecutionPlanCompletedEvent(ExecutionPlan plan, boolean success, Object result,
                                                    String errorMessage, long duration, String traceId) {
        try {
            eventBus.publish(new ExecutionPlanCompletedEvent(plan, success, result, errorMessage, duration, traceId));
        } catch (Exception e) {
            log.warn("发布 ExecutionPlanCompletedEvent 失败", e);
        }
    }

    /**
     * 进度回调兜底
     * <p>
     * 监听器写 SSE 时可能因为客户端断开抛异常。那属于正常情况，
     * 绝不能让它冒泡——否则会被上层的 catch 当成「执行失败」，把 plan 标成 FAILED。
     *
     * @param context 上下文（取其监听器）
     * @param action  回调动作
     */
    private void notifyQuietly(AgentContext context, Consumer<ExecutionProgressListener> action) {
        try {
            action.accept(context.getProgressListener());
        } catch (Exception e) {
            log.warn("进度回调失败，已忽略: {}", e.getMessage());
        }
    }
}