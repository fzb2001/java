package com.example.miniaagent.loop;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.llm.HistoryTextRenderer;
import com.example.miniaagent.llm.LlmClient;
import com.example.miniaagent.llm.LlmException;
import com.example.miniaagent.llm.LlmMessage;
import com.example.miniaagent.llm.LlmProperties;
import com.example.miniaagent.llm.LlmRequest;
import com.example.miniaagent.llm.LlmResponse;
import com.example.miniaagent.llm.LlmToolCall;
import com.example.miniaagent.memory.service.MemoryService;
import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.model.PlanStatus;
import com.example.miniaagent.planner.model.PlanStep;
import com.example.miniaagent.planner.model.PlanStepStatus;
import com.example.miniaagent.planner.port.ActionCatalog;
import com.example.miniaagent.planner.port.ActionDescriptor;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import com.example.miniaagent.runtime.progress.ExecutionProgressListener;
import com.example.miniaagent.tool.Tool;
import com.example.miniaagent.tool.ToolRegistry;
import com.example.miniaagent.tool.ToolSelection;
import com.example.miniaagent.tool.ToolSelector;
import com.example.miniaagent.tool.model.CapabilityMetadata;
import com.example.miniaagent.tool.model.ToolMetadata;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 工具循环执行器（Agent Loop）
 * <p>
 * 与「一次性计划 + 固定步执行」的根本区别：<b>下一步做什么由模型在看到上一步结果后决定</b>。
 * 代码不预先排步骤，只负责四件事：
 * <ol>
 *   <li>把可用工具声明成 schema，随每次调用发给模型</li>
 *   <li>执行模型点名的工具，把结果（含错误）原样回灌</li>
 *   <li>提供上下限（轮次 / 调用次数 / 结果长度），防止绕圈与上下文爆炸</li>
 *   <li>把每一步记进 ExecutionHistory 与 ExecutionPlan，让 Trace / 前端时间线照旧可用</li>
 * </ol>
 * <p>
 * <b>收尾判据只有一条</b>：模型本轮不再返回 tool_calls。没有本地启发式、没有「步数够了就停」，
 * 否则等于用代码替模型判断任务是否完成。
 * <p>
 * <b>工具失败不中断执行</b>：异常被转换成以 {@code ERROR:} 开头的工具消息回灌，
 * 模型可以换参数、换工具或如实说明做不到——这正是循环相对计划模式的价值所在。
 * <p>
 * 替换范围：MemoryLoadNode + PlannerNode + ExecutorNode + ResponderNode 四个节点，
 * 记忆的读写在本类内完成，语义与 MemoryPersistNode 保持一致（落库失败不影响主流程）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AgentLoopExecutor {

    private static final String TRUNCATED_MARK = "\n…(工具输出已截断)";
    private static final int MAX_ERROR_CHARS = 500;

    private final LlmClient llmClient;
    private final LlmProperties llmProperties;
    private final AgentLoopProperties loopProperties;
    private final ToolRegistry toolRegistry;
    private final ToolSelector toolSelector;
    private final ActionCatalog actionCatalog;
    private final MemoryService memoryService;
    private final ObjectMapper objectMapper;

    /**
     * 是否启用循环模式
     */
    public boolean isEnabled() {
        return loopProperties.isEnabled();
    }

    /**
     * 跑一次完整执行：加载历史 → 模型与工具交替 → 收尾 → 落库
     *
     * @param agent   Agent 定义
     * @param context 运行上下文
     * @param result  执行结果载体
     * @return 填充了 data / plan 的结果
     */
    public RuntimeResult execute(Agent agent, AgentContext context, RuntimeResult result) {
        long startedAt = System.currentTimeMillis();
        loadHistory(context);

        List<ActionDescriptor> actions = actionCatalog.listActions();
        if (actions.isEmpty()) {
            throw new LlmException("没有可用的工具：ToolRegistry 为空，模型无从选择");
        }

        ExecutionPlan plan = newPlan(context);
        result.setPlan(plan);

        List<Map<String, Object>> tools = LoopToolSchemas.build(actions);
        List<LlmMessage> messages = new ArrayList<>();
        messages.add(LlmMessage.system(systemPrompt(agent)));
        messages.add(LlmMessage.user(userPrompt(agent, context)));

        String answer;
        try {
            answer = runLoop(context, plan, tools, messages);
        } catch (RuntimeException e) {
            // 失败时把计划标成 FAILED，否则轨迹里会留下「running 但 success=false」的自相矛盾状态
            plan.setStatus(PlanStatus.FAILED);
            plan.touch();
            throw e;
        }

        plan.setStatus(PlanStatus.FINISHED);
        plan.touch();

        result.setData(answer);
        result.setSuccess(true);
        result.setMessage("Execution completed successfully");

        ExecutionProgressListener listener = context.getProgressListener();
        // 循环内的模型调用是非流式的：答案在收尾时才拿到，整段推送一次。
        // done 事件还会带完整回答，前端因此不会因为只收到一帧而缺字。
        listener.onAnswerDelta(answer);
        listener.onAnswerFinished(answer, false);

        persistTurn(context, result, answer);

        log.info("工具循环结束: traceId={}, 轮次={}, 工具步骤={}, 耗时={}ms",
                context.getTraceId(), countModelCalls(plan), plan.getSteps().size(),
                System.currentTimeMillis() - startedAt);
        return result;
    }

    // ------------------------------------------------------------------ 循环主体

    /**
     * 模型与工具交替，直到模型不再请求工具
     */
    private String runLoop(AgentContext context, ExecutionPlan plan,
                           List<Map<String, Object>> tools, List<LlmMessage> messages) {
        int turns = 0;
        int toolCalls = 0;

        while (true) {
            if (turns >= loopProperties.getMaxTurns()) {
                throw new LlmException("工具循环达到上限 " + loopProperties.getMaxTurns()
                        + " 轮仍未收尾，已中止。最后一步通常是在重复调用同一工具，请检查提示词或工具返回是否符合预期");
            }
            turns++;

            LlmResponse response = callModel(messages, tools, context);
            List<LlmToolCall> calls = response.getToolCalls() == null
                    ? List.of() : response.getToolCalls();

            if (calls.isEmpty()) {
                String content = response.getContent();
                if (!StringUtils.hasText(content)) {
                    throw new LlmException("模型既没有调用工具也没有给出回答（finish_reason="
                            + response.getFinishReason() + "）");
                }
                log.info("模型在第 {} 轮判断任务已完成，进入作答", turns);
                return content;
            }

            // assistant 的 tool_calls 必须回放，否则下一轮模型看不到自己调过什么
            messages.add(LlmMessage.assistantToolCalls(response.getContent(), calls));

            for (LlmToolCall call : calls) {
                if (toolCalls >= loopProperties.getMaxToolCalls()) {
                    throw new LlmException("工具调用次数达到上限 " + loopProperties.getMaxToolCalls() + "，已中止");
                }
                toolCalls++;
                messages.add(runTool(context, plan, call));
            }
        }
    }

    private LlmResponse callModel(List<LlmMessage> messages, List<Map<String, Object>> tools,
                                  AgentContext context) {
        LlmRequest request = LlmRequest.builder()
                .model(llmProperties.getModel())
                .messages(messages)
                .tools(tools)
                .temperature(loopProperties.getTemperature())
                .build();
        LlmResponse response = llmClient.chat(request);
        // 每轮都要记：循环的 token 成本是「轮次 × 上下文」，只看单次调用会严重低估
        context.getLlmCallStats().record(response);
        return response;
    }

    // ------------------------------------------------------------------ 单次工具执行

    /**
     * 执行一次工具调用，并把结果装成 tool 消息
     * <p>
     * 任何失败都在这里被转换成可读的错误消息，不向上抛：
     * 抛出去等于「整条任务失败」，而模型完全有能力根据错误换个做法。
     */
    private LlmMessage runTool(AgentContext context, ExecutionPlan plan, LlmToolCall call) {
        String action = call.getName();
        PlanStep step = startStep(context, plan, action);
        long stepStart = System.currentTimeMillis();

        Map<String, Object> arguments;
        try {
            arguments = parseArguments(call.getArguments());
        } catch (Exception e) {
            String error = "参数不是合法 JSON：" + abbreviate(e.getMessage());
            failStep(context, plan, step, error, stepStart, null);
            return LlmMessage.tool(call.getId(), "ERROR: " + error);
        }

        try {
            ResolvedTool resolved = resolve(action, context);
            Object output = resolved.tool().execute(arguments);

            long duration = System.currentTimeMillis() - stepStart;
            step.setStatus(PlanStepStatus.SUCCESS);
            step.setResult(output);

            recordHistory(context, step, resolved.tool().getClass().getSimpleName(),
                    arguments, output, true, null, duration, resolved.selection());
            finishStep(context, plan, step, true, duration);

            return LlmMessage.tool(call.getId(), shorten(toJson(output)));
        } catch (Exception e) {
            String error = StringUtils.hasText(e.getMessage()) ? e.getMessage() : e.getClass().getSimpleName();
            failStep(context, plan, step, error, stepStart, arguments);
            return LlmMessage.tool(call.getId(), "ERROR: " + abbreviate(error));
        }
    }

    private void failStep(AgentContext context, ExecutionPlan plan, PlanStep step,
                          String error, long stepStart, Map<String, Object> arguments) {
        long duration = System.currentTimeMillis() - stepStart;
        step.setStatus(PlanStepStatus.FAILED);
        step.setErrorMessage(error);
        recordHistory(context, step, "unknown", arguments, null, false, error, duration, null);
        finishStep(context, plan, step, false, duration);
        log.warn("工具执行失败（已回灌给模型）: action={}, error={}", step.getAction(), error);
    }

    /**
     * 两阶段解析：action → 候选能力 → 候选工具 → 实例
     * <p>
     * 与计划模式共用同一套解析与选择器，保证「同一次调用在两种模式下选中同一个实现」。
     */
    private ResolvedTool resolve(String action, AgentContext context) {
        List<CapabilityMetadata> capabilities = toolRegistry.matchCapabilities(action);
        if (capabilities.isEmpty()) {
            throw new IllegalStateException("没有匹配的工具：" + action + "（可用工具见本轮 tools 声明）");
        }
        String capabilityId = toolSelector.selectCapability(action, capabilities, context);
        if (capabilityId == null) {
            throw new IllegalStateException("能力选择失败：" + action);
        }
        List<ToolMetadata> candidates = toolRegistry.getToolMetadata(capabilityId, action);
        if (candidates.isEmpty()) {
            throw new IllegalStateException("能力 " + capabilityId + " 下没有可执行工具：" + action);
        }
        ToolSelection selection = toolSelector.selectTool(action, capabilityId, candidates, context);
        if (selection == null) {
            throw new IllegalStateException("工具选择失败：" + action);
        }
        Tool tool = toolRegistry.resolveTool(capabilityId, selection.toolId());
        if (tool == null) {
            throw new IllegalStateException("工具定位失败：" + capabilityId + "/" + selection.toolId());
        }
        return new ResolvedTool(tool, selection);
    }

    /**
     * 解析模型给的参数 JSON
     * <p>
     * 解析失败不在这里抛给上层，而是由调用方转成工具错误消息——模型能自己纠正格式。
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> parseArguments(String raw) {
        if (!StringUtils.hasText(raw) || "{}".equals(raw.trim())) {
            return new LinkedHashMap<>();
        }
        Object parsed;
        try {
            parsed = objectMapper.readValue(raw, Object.class);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("参数不是合法 JSON：" + e.getOriginalMessage(), e);
        }
        if (!(parsed instanceof Map)) {
            throw new IllegalArgumentException("参数必须是 JSON 对象，实际为 "
                    + (parsed == null ? "null" : parsed.getClass().getSimpleName()));
        }
        return new LinkedHashMap<>((Map<String, Object>) parsed);
    }

    // ------------------------------------------------------------------ 计划与轨迹

    /**
     * 合成一个空白计划：循环开始前没有步骤，也不知道会有几步
     * <p>
     * 仍然建计划对象，是为了让 Trace、前端时间线与 toolCalls 统计三条链路零改动地复用——
     * 它们读的是 ExecutionPlan 与 ExecutionHistory，而不是「计划是否预先算好」。
     */
    private ExecutionPlan newPlan(AgentContext context) {
        ExecutionPlan plan = new ExecutionPlan();
        plan.setPlanId("loop-" + UUID.randomUUID());
        plan.setName("工具循环");
        plan.setGoal(context.getUserInput());
        plan.setStatus(PlanStatus.RUNNING);
        plan.setCurrentStep(0);
        plan.setCreateTime(LocalDateTime.now());
        plan.touch();
        return plan;
    }

    private PlanStep startStep(AgentContext context, ExecutionPlan plan, String action) {
        PlanStep step = new PlanStep();
        int index = plan.getSteps().size();
        step.setStepId("loop-step-" + (index + 1));
        step.setName(action);
        step.setAction(action);
        step.setStatus(PlanStepStatus.RUNNING);
        plan.addStep(step);
        plan.setCurrentStep(index);
        plan.touch();

        // total 用「当前已发生的步数」而不是总数：循环模式没有总数，传 -1 前端会不显示计数
        context.getProgressListener().onStepStarted(step, index, index + 1);
        return step;
    }

    private void finishStep(AgentContext context, ExecutionPlan plan, PlanStep step,
                            boolean success, long durationMs) {
        plan.touch();
        context.getProgressListener().onStepFinished(step, success, durationMs);
    }

    private void recordHistory(AgentContext context, PlanStep step, String toolName,
                               Map<String, Object> input, Object output, boolean success,
                               String errorMessage, long duration, ToolSelection selection) {
        context.getExecutionHistory().addEntry(
                step.getStepId(),
                step.getAction(),
                toolName,
                input,
                output,
                success,
                errorMessage,
                duration,
                selection == null ? null : selection.reason(),
                selection == null ? null : selection.source());
    }

    // ------------------------------------------------------------------ 上下文

    private void loadHistory(AgentContext context) {
        String conversationId = context.getConversationId();
        if (!StringUtils.hasText(conversationId)) {
            return;
        }
        try {
            context.setConversationHistory(memoryService.loadWindow(conversationId));
        } catch (Exception e) {
            // 记忆是增强能力：读不到历史也要能回答当前问题
            log.warn("加载会话历史失败，按空历史执行: conversationId={}, error={}", conversationId, e.getMessage());
        }
    }

    private void persistTurn(AgentContext context, RuntimeResult result, String answer) {
        String conversationId = context.getConversationId();
        if (!StringUtils.hasText(conversationId)) {
            return;
        }
        String traceId = StringUtils.hasText(result.getTraceId()) ? result.getTraceId() : context.getTraceId();
        try {
            memoryService.appendUserMessage(conversationId, context.getAgentId(), context.getUserId(),
                    context.getUserInput(), traceId);
            memoryService.appendAssistantMessage(conversationId, context.getAgentId(), context.getUserId(),
                    answer, traceId);
        } catch (Exception e) {
            log.warn("记忆持久化失败，已忽略: conversationId={}, error={}", conversationId, e.getMessage());
        }
    }

    private String systemPrompt(Agent agent) {
        return """
                你是一个可以调用工具的 Agent。你的任务是通过调用工具获取真实信息，然后给出结论。

                【工作方式】
                1. 需要外部数据时才调用工具；一轮可以调用一个，也可以调用多个。
                2. 每轮你都会收到工具的真实返回值或错误信息，据此决定下一步。
                3. 信息足够回答时立刻停止调用工具，直接输出最终回答。
                4. 工具报错时不要原样重试：换参数、换工具，或说明为什么做不到。同一工具同一参数最多重试一次。
                5. 只使用工具实际返回的数据，不要编造数值、日志或结论；数据不足时如实说明缺什么。
                6. 不要为了走完整条流程而调用用不上的工具。
                7. 调用下游工具时，把上游工具的输出对象<b>原样</b>作为参数传入：
                   不要自己合并、改名、裁剪字段，也不要拼装成新对象。
                   需要多份证据时，用工具声明里的多个参数分别传入（如 traces、logs、dependencyLogs）。
                8. 最终回答用中文，先给结论再给依据，不要输出 JSON，不要复述工具原始报文。

                【当前 Agent】
                名称：%s
                描述：%s
                职责：%s
                """.formatted(
                safe(agent.getName()),
                safe(agent.getDescription()),
                safe(agent.getSystemPrompt()));
    }

    private String userPrompt(Agent agent, AgentContext context) {
        StringBuilder prompt = new StringBuilder(256);
        String history = HistoryTextRenderer.render(
                context.getConversationHistory(), llmProperties.getHistoryMaxChars());
        if (StringUtils.hasText(history)) {
            prompt.append("历史对话（用于理解指代，不要直接回复这些内容）：\n")
                    .append(history).append('\n');
        }
        prompt.append("用户请求：").append(safe(context.getUserInput()));
        if (context.getVariables() != null && !context.getVariables().isEmpty()) {
            prompt.append("\n额外变量：").append(context.getVariables());
        }
        return prompt.toString();
    }

    // ------------------------------------------------------------------ 小工具

    private int countModelCalls(ExecutionPlan plan) {
        // 轮次没有单独存字段：用步骤数与调用次数无法反推，这里只用于日志，取步骤数近似
        return plan.getSteps().size();
    }

    private String shorten(String text) {
        if (text == null) {
            return "";
        }
        int max = loopProperties.getMaxToolResultChars();
        if (text.length() <= max) {
            return text;
        }
        return text.substring(0, max) + TRUNCATED_MARK + "（共 " + text.length() + " 字符）";
    }

    private String toJson(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof String text) {
            return text;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            log.debug("工具输出无法序列化为 JSON，退化为 toString: {}", e.getMessage());
            return String.valueOf(value);
        }
    }

    private String abbreviate(String text) {
        if (text == null) {
            return "";
        }
        String singleLine = text.replaceAll("\\s+", " ").trim();
        return singleLine.length() <= MAX_ERROR_CHARS
                ? singleLine
                : singleLine.substring(0, MAX_ERROR_CHARS) + "…";
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }

    /**
     * 解析结果：Tool 实例 + 选择依据（供执行历史记录）
     */
    private record ResolvedTool(Tool tool, ToolSelection selection) {
    }
}
