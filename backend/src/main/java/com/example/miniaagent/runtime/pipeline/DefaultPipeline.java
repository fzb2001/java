package com.example.miniaagent.runtime.pipeline;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.agent.domain.ExecutionHistory.HistoryEntry;
import com.example.miniaagent.event.EventBus;
import com.example.miniaagent.event.ExecutionPlanCompletedEvent;
import com.example.miniaagent.event.PlanStepCompletedEvent;
import com.example.miniaagent.event.PlanStepStartedEvent;
import com.example.miniaagent.loop.AgentLoopExecutor;
import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.model.PlanStatus;
import com.example.miniaagent.planner.model.PlanStep;
import com.example.miniaagent.planner.model.PlanStepStatus;
import com.example.miniaagent.reflection.core.ReflectionAction;
import com.example.miniaagent.reflection.core.ReflectionPort;
import com.example.miniaagent.reflection.core.ReflectionRequest;
import com.example.miniaagent.reflection.core.ReflectionVerdict;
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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Pipeline 默认实现
 * <p>
 * Pipeline 是 Agent Runtime 中负责执行 ExecutionPlan 的核心模块。
 * <p>
 * 执行失败默认 Fail-Fast；启用 Reflection 后，单步失败会先交给
 * {@link ReflectionPort} 判断「重试 / 换工具 / 放弃」，整条执行最多重试一次。
 * 无论结论如何，最终仍是「一步失败即终止计划」，不做多轮反思。
 * <p>
 * 核心执行流程：
 * 1. 获取当前待执行的 Step
 * 2. 准备输入参数（从 RuntimeData 中按 inputMapping 提取）
 * 3. 查找 Tool 并执行
 * 4. 将结果存入 RuntimeData（使用 outputKey）
 * 5. 更新 Step 状态为 SUCCESS，推进 currentStep 索引
 * <p>
 * 执行失败策略见 docs/design/pipeline.md 与 docs/design/reflection.md
 */
@Slf4j
@Component
public class DefaultPipeline implements Pipeline {

    /**
     * 单条执行允许的重试次数（PRD M3：最多重试 1 次）
     * <p>
     * 是「每次 executePlan 一份」的局部预算，不是全局状态：多请求并发时互不影响。
     */
    private static final int RETRY_BUDGET = 1;

    private final List<PipelineNode> nodes;
    private final ToolRegistry toolRegistry;
    private final ToolSelector toolSelector;
    private final EventBus eventBus;
    private final ReflectionPort reflection;
    /**
     * 工具循环执行器；为 null 表示未装配（单测或循环关闭），此时只走节点模式
     */
    private final AgentLoopExecutor agentLoop;

    @Autowired
    public DefaultPipeline(List<PipelineNode> nodes, ToolRegistry toolRegistry,
                           ToolSelector toolSelector, EventBus eventBus, ReflectionPort reflection,
                           AgentLoopExecutor agentLoop) {
        // 节点在构造期确定（由 Spring 注入），运行期不允许增删，避免并发修改单例状态
        this.nodes = List.copyOf(nodes);
        this.toolRegistry = toolRegistry;
        this.toolSelector = toolSelector;
        this.eventBus = eventBus;
        this.reflection = reflection;
        this.agentLoop = agentLoop;
    }

    /**
     * 测试用构造器：不启用循环，只走节点模式
     */
    public DefaultPipeline(List<PipelineNode> nodes, ToolRegistry toolRegistry,
                           ToolSelector toolSelector, EventBus eventBus, ReflectionPort reflection) {
        this(nodes, toolRegistry, toolSelector, eventBus, reflection, null);
    }

    /**
     * 测试用构造器：不启用反思，行为等价于纯 Fail-Fast
     *
     * @param nodes        节点
     * @param toolRegistry 工具注册中心
     * @param toolSelector 工具选择器
     * @param eventBus     事件总线
     */
    public DefaultPipeline(List<PipelineNode> nodes, ToolRegistry toolRegistry,
                           ToolSelector toolSelector, EventBus eventBus) {
        this(nodes, toolRegistry, toolSelector, eventBus, ReflectionPort.noop(), null);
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
        // 循环模式：模型每轮看到上一步结果再决定下一步，由模型自己判断收尾。
        // 这里直接返回，跳过 MemoryLoad / Planner / Executor / Responder 四个节点——
        // 记忆的读写由循环执行器自己完成，语义与两个记忆节点一致。
        if (agentLoop != null && agentLoop.isEnabled()) {
            log.info("========== Pipeline 进入工具循环模式 ==========");
            return agentLoop.execute(agent, context, result);
        }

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
            // 反思重试预算：整条执行共享一份，避免「每步各重试一次」把总次数放大
            int remainingRetries = RETRY_BUDGET;
            // 换工具后不再回退到已经失败过的工具
            Set<String> excludedToolIds = new HashSet<>();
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
                ResolvedTool resolved = null;
                try {
                    // 3. 准备输入参数（从 RuntimeData 中按 inputMapping 提取）- 文档 §7
                    Map<String, Object> toolInput = prepareInput(currentStep, context);

                    // 4. 两阶段解析 Tool 并执行（ADR-005：先选 Capability，再选 Tool）
                    String action = currentStep.getAction();
                    resolved = resolveToolForStep(action, context, excludedToolIds);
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
                    long stepDuration = System.currentTimeMillis() - stepStartTime;

                    currentStep.setStatus(PlanStepStatus.FAILED);
                    currentStep.setErrorMessage(e.getMessage());

                    // 失败后先问一句「再试一次、换个工具，还是放弃」
                    ReflectionVerdict verdict = consultReflection(
                            plan, currentStep, stepIndex, resolved, e, context, excludedToolIds);

                    if (verdict.canRetry() && remainingRetries > 0) {
                        remainingRetries--;
                        if (verdict.action() == ReflectionAction.SWITCH_TOOL && resolved != null) {
                            excludedToolIds.add(resolved.selection().toolId());
                        }

                        currentStep.setRetryCount(currentStep.getRetryCount() + 1);
                        currentStep.setStatus(PlanStepStatus.RUNNING);
                        currentStep.setErrorMessage(null);

                        // 重试不推进 currentStep：下一轮重新执行同一步。
                        // 这次失败也要留痕，否则轨迹里只看到成功的一次，看不出「试过什么」。
                        HistoryEntry retryEntry = context.getExecutionHistory().addEntry(
                                currentStep.getStepId(),
                                currentStep.getAction(),
                                tool != null ? tool.getClass().getSimpleName() : currentStep.getAction(),
                                null,
                                null,
                                false,
                                e.getMessage(),
                                stepDuration
                        );
                        retryEntry.setReflection(verdict.toTraceText());
                        retryEntry.setRetryCount(currentStep.getRetryCount());

                        log.warn("步骤 {} 失败（{}），反思结论 {}，开始第 {} 次重试",
                                currentStep.getName(), e.getMessage(), verdict.toTraceText(),
                                currentStep.getRetryCount());
                        plan.touch();
                        continue;
                    }

                    log.error("步骤执行失败: {}（反思结论：{}）", currentStep.getName(), verdict.toTraceText(), e);

                    publishPlanStepCompletedEvent(plan, currentStep, false, null, e.getMessage(), stepDuration, context.getTraceId());
                    notifyQuietly(context, listener -> listener.onStepFinished(currentStep, false, stepDuration));

                    HistoryEntry failedEntry = context.getExecutionHistory().addEntry(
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
                    failedEntry.setReflection(verdict.toTraceText());
                    failedEntry.setRetryCount(currentStep.getRetryCount());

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
     * @param action           能力单元标识
     * @param context          Agent 运行上下文
     * @param excludedToolIds  本次执行中已失败、不再参与选择的工具（换工具重试时累积）
     * @return 可执行的 Tool 实例；任一步骤无候选/选择失败返回 null
     */
    private ResolvedTool resolveToolForStep(String action, AgentContext context, Set<String> excludedToolIds) {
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
        // 过滤掉已失败的实现：反思判定「换工具」后，不能又把同一个工具选回来
        List<ToolMetadata> toolCandidates = toolRegistry.getToolMetadata(capabilityId, action).stream()
                .filter(metadata -> metadata.getToolId() == null
                        || !excludedToolIds.contains(metadata.getToolId()))
                .toList();
        if (toolCandidates.isEmpty()) {
            log.warn("能力 {} 下没有可执行工具（已排除 {}）: {}", capabilityId, excludedToolIds, action);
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
        return new ResolvedTool(tool, selection, capabilityId);
    }

    /**
     * 步骤解析结果：Tool 实例 + 选择依据 + 命中的能力域
     * <p>
     * 带上 capabilityId 是为了反思时能列出「同一能力域下还能换哪个工具」。
     */
    private record ResolvedTool(Tool tool, ToolSelection selection, String capabilityId) {
    }

    /**
     * 请求反思：失败后该重试、换工具还是放弃
     * <p>
     * 三条兜底规则，都是为了防止「反思本身变成新的故障源」：
     * <ul>
     *   <li>端口抛异常 → 放弃（绝不因为反思失败而重试）</li>
     *   <li>建议换工具但没有其他候选 → 放弃（否则会反复选回同一个）</li>
     *   <li>建议的工具不在候选内 → 退化为候选中的第一个</li>
     * </ul>
     *
     * @param plan    所属计划
     * @param step    失败的步骤
     * @param index   步骤下标
     * @param resolved 本次解析到的工具，可能为 null（工具解析阶段就失败）
     * @param error   失败原因
     * @param context 执行上下文
     * @param excludedToolIds 已排除的工具
     * @return 结论，永不为 null
     */
    private ReflectionVerdict consultReflection(ExecutionPlan plan, PlanStep step, int index,
                                                ResolvedTool resolved, Exception error,
                                                AgentContext context, Set<String> excludedToolIds) {
        String capabilityId = resolved == null ? null : resolved.capabilityId();
        String toolId = resolved == null ? null : resolved.selection().toolId();
        List<String> alternatives = listAlternativeToolIds(step.getAction(), capabilityId, toolId, excludedToolIds);

        // 进入反思阶段：计划状态在这段时间里应该是 REFLECTION，而不是含糊的 STEP_EXECUTING
        plan.setStatus(PlanStatus.REFLECTION);
        plan.touch();

        ReflectionVerdict verdict;
        try {
            verdict = reflection.decide(
                    new ReflectionRequest(plan, step, index, capabilityId, toolId,
                            error.getMessage(), alternatives),
                    context);
        } catch (Exception e) {
            log.warn("反思调用异常，按放弃处理: step={}", step.getStepId(), e);
            return ReflectionVerdict.abort("反思调用异常");
        }

        if (verdict == null) {
            return ReflectionVerdict.abort("反思无结论");
        }
        if (verdict.action() == ReflectionAction.SWITCH_TOOL) {
            if (alternatives.isEmpty()) {
                log.info("反思建议换工具，但能力 {} 下没有其他候选，降级为放弃", capabilityId);
                return ReflectionVerdict.abort(verdict.reason());
            }
            if (verdict.suggestedTool() == null || !alternatives.contains(verdict.suggestedTool())) {
                return ReflectionVerdict.switchTool(verdict.reason(), alternatives.get(0));
            }
        }
        return verdict;
    }

    /**
     * 列出同一能力域下、除当前工具与已排除工具之外的可选工具
     */
    private List<String> listAlternativeToolIds(String action, String capabilityId,
                                                 String toolId, Set<String> excludedToolIds) {
        if (capabilityId == null) {
            return List.of();
        }
        return toolRegistry.getToolMetadata(capabilityId, action).stream()
                .map(ToolMetadata::getToolId)
                .filter(id -> id != null && !id.equals(toolId) && !excludedToolIds.contains(id))
                .toList();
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