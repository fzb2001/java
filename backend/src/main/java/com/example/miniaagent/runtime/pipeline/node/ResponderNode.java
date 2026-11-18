package com.example.miniaagent.runtime.pipeline.node;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.llm.HistoryTextRenderer;
import com.example.miniaagent.llm.LlmClient;
import com.example.miniaagent.llm.LlmMessage;
import com.example.miniaagent.llm.LlmProperties;
import com.example.miniaagent.llm.LlmRequest;
import com.example.miniaagent.llm.LlmResponse;
import com.example.miniaagent.llm.LlmStreamHandler;
import com.example.miniaagent.llm.stream.SseStreamParser;
import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.model.PlanStep;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import com.example.miniaagent.runtime.pipeline.PipelineNode;
import com.example.miniaagent.runtime.progress.ExecutionProgressListener;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.StringJoiner;

/**
 * 作答节点
 * <p>
 * 执行完计划后、落库前，让模型基于「用户问题 + 历史对话 + 各步工具结果」生成最终回答。
 * <p>
 * 为什么需要它：在此之前 {@code RuntimeResult.data} 直接等于最后一步工具的输出，
 * 也就是固定的报告模板——用户追问「那怎么修复」时，链路里没有任何环节去回答这个问题
 * （模型只参与规划与选工具，且看不到工具结果）。本节点补上「作答」这个位置。
 * <p>
 * 设计取舍：
 * <ul>
 *   <li><b>回答 = 模型输出，不是工具输出</b>：报告模板只是素材之一，形态由模型用 markdown 组织；
 *       前端按 markdown 渲染，所以这里不再清理 ** / 反引号 / 代码围栏</li>
 *   <li><b>空计划也作答</b>：Planner 判定本次不需要工具时输出 `steps: []`，此时走「无实时数据」提示词，
 *       要求模型声明未查询、不得编造数值（ADR-009）</li>
 *   <li><b>有步骤却无结果时跳过</b>：那属于工具失败，不能用常识掩盖，也不该把异常藏进回答</li>
 *   <li><b>流式优先</b>：传输层注入了 {@link ExecutionProgressListener} 且
 *       {@code app.llm.stream-enabled=true} 时边生成边推送；同步接口走阻塞调用，行为不变</li>
 *   <li><b>插在 Persist 之前</b>（@Order(3)）：落库的 assistant 消息取自 {@code result.data}，
 *       只有先作答才能把回答写进会话历史</li>
 *   <li><b>失败绝不阻断主流程</b>：作答失败不抛异常、不把执行判成失败</li>
 * </ul>
 * <p>
 * 符合 AP-012: Context 负责数据共享，节点之间只通过 AgentContext 交换数据
 */
@Slf4j
@Component
@Order(3)
@RequiredArgsConstructor
public class ResponderNode implements PipelineNode {

    /**
     * 单个工具结果写入提示词的最大字符数：报告约 300 字，留足余量但避免多步叠加挤爆上下文
     */
    private static final int MAX_STEP_RESULT_CHARS = 1200;

    /**
     * 输出被截断的 finish_reason
     */
    private static final String FINISH_LENGTH = "length";

    private final LlmClient llmClient;
    private final LlmProperties properties;
    private final ObjectMapper objectMapper;

    @Override
    public RuntimeResult execute(Agent agent, AgentContext context, RuntimeResult result) {
        if (!isAvailable()) {
            return result;
        }
        // 执行失败时保留原始错误，不让模型编造"失败原因"
        if (!Boolean.TRUE.equals(result.getSuccess())) {
            log.debug("执行失败，跳过作答");
            return result;
        }
        if (!StringUtils.hasText(context.getUserInput())) {
            log.debug("无用户输入，跳过作答");
            return result;
        }
        ExecutionPlan plan = context.getExecutionPlan() != null
                ? context.getExecutionPlan()
                : result.getPlan();
        if (plan == null) {
            log.debug("无执行计划，跳过作答");
            return result;
        }

        String executionResults = formatStepResults(plan.getSteps());
        boolean hasToolResults = StringUtils.hasText(executionResults);
        // 计划跑过步骤，却一个结果都没拿到：属异常，保留原始输出，不要用常识掩盖工具失败
        if (!hasToolResults && plan.getStepCount() > 0) {
            log.debug("计划有 {} 步但没有任何工具结果，保留原始输出", plan.getStepCount());
            return result;
        }
        // 剩下两种情况都继续作答：
        // - 有工具结果：基于数据回答（既有行为）
        // - 空计划（stepCount == 0）：模型判定本次不需要工具，用通用知识回答并声明未查询
        if (!hasToolResults) {
            log.debug("空计划，使用通用知识作答: traceId={}", context.getTraceId());
        }

        LlmRequest request = LlmRequest.builder()
                .model(properties.getModel())
                .messages(List.of(
                        LlmMessage.system(buildSystemPrompt(hasToolResults)),
                        LlmMessage.user(buildUserPrompt(agent, context, executionResults, hasToolResults))))
                .temperature(properties.getTemperature())
                .maxTokens(properties.getMaxTokens())
                .jsonMode(false)
                .build();

        ExecutionProgressListener listener = context.getProgressListener();
        if (listener.streamsAnswer() && properties.isStreamEnabled()) {
            return streamAnswer(request, context, result, listener);
        }
        return blockingAnswer(request, context, result, true);
    }

    /**
     * 流式作答：边生成边推给前端
     */
    private RuntimeResult streamAnswer(LlmRequest request, AgentContext context, RuntimeResult result,
                                       ExecutionProgressListener listener) {
        long start = System.currentTimeMillis();
        StringBuilder accumulated = new StringBuilder();
        boolean truncated = false;

        try {
            LlmResponse response = llmClient.streamChat(request, new LlmStreamHandler() {
                @Override
                public void onContent(String delta) {
                    if (!StringUtils.hasText(delta)) {
                        return;
                    }
                    accumulated.append(delta);
                    // 客户端断开时写 SSE 会抛异常，不能让它打断读取
                    notifyQuietly(() -> listener.onAnswerDelta(delta));
                }

                @Override
                public boolean isCancelled() {
                    return listener.isCancelled();
                }
            });

            context.getLlmCallStats().record(response);
            truncated = isTruncated(response.getFinishReason()) || listener.isCancelled();
            if (truncated) {
                log.warn("作答被中断: traceId={}, finishReason={}, 已输出={} 字",
                        context.getTraceId(), response.getFinishReason(), accumulated.length());
            }
        } catch (Exception e) {
            truncated = true;
            if (accumulated.length() == 0) {
                // 一次增量都没拿到：可能是端点拒绝 stream 参数（部分中转网关），退回阻塞调用再试一次
                log.warn("流式作答失败且无增量，改走阻塞调用: traceId={}, error={}",
                        context.getTraceId(), e.getMessage());
                return blockingFallback(request, context, result, listener);
            }
            log.warn("流式作答中断，保留已输出内容: traceId={}, 已输出={} 字, error={}",
                    context.getTraceId(), accumulated.length(), e.getMessage());
        }

        return finishAnswer(result, context, listener, accumulated.toString(), truncated, start);
    }

    /**
     * 流式完全失败后的阻塞兜底
     * <p>
     * 与同步接口不同：这里**不再退回工具原始输出**。既然选了流式，回答就该来自模型；
     * 拿一份报告模板顶上去，正是本次改造要消灭的形态。所以拿不到就明确置空，
     * 由传输层回报「回答生成失败」。
     */
    private RuntimeResult blockingFallback(LlmRequest request, AgentContext context,
                                           RuntimeResult result, ExecutionProgressListener listener) {
        RuntimeResult fallback = blockingAnswer(request, context, result, false);
        String text = fallback.getData() instanceof String value ? value : "";
        boolean empty = !StringUtils.hasText(text);
        if (!empty) {
            // 一次性补推：前端至少能看到完整回答，而不是空着
            notifyQuietly(() -> listener.onAnswerDelta(text));
        }
        notifyQuietly(() -> listener.onAnswerFinished(text, empty));
        return fallback;
    }

    /**
     * 阻塞作答：同步接口的既有行为
     *
     * @param allowToolFallback 拿不到回答时是否保留工具原始输出。
     *                          同步接口为 true（兼容底线），流式兜底为 false
     */
    private RuntimeResult blockingAnswer(LlmRequest request, AgentContext context,
                                         RuntimeResult result, boolean allowToolFallback) {
        long start = System.currentTimeMillis();
        try {
            LlmResponse response = llmClient.chat(request);
            context.getLlmCallStats().record(response);
            String answer = clean(response.getContent());
            if (!StringUtils.hasText(answer)) {
                if (allowToolFallback) {
                    // 兼容底线：同步路径没有流可推，保留工具原始输出，保证演示与 CI 有结果
                    log.warn("作答为空，保留原始工具输出: traceId={}", context.getTraceId());
                } else {
                    result.setData("");
                }
                return result;
            }
            result.setData(answer);
            log.info("作答完成: model={}, 长度={}, 耗时={}ms",
                    response.getModel(), answer.length(), System.currentTimeMillis() - start);
            return result;
        } catch (Exception e) {
            if (allowToolFallback) {
                log.warn("作答失败，保留原始工具输出: traceId={}, error={}", context.getTraceId(), e.getMessage());
            } else {
                log.warn("作答失败: traceId={}, error={}", context.getTraceId(), e.getMessage());
                result.setData("");
            }
            return result;
        }
    }

    /**
     * 收口流式结果
     * <p>
     * 与阻塞路径的差异：一条增量都没有时**不接受**工具原始输出当回答
     * （那正是本次改造要消灭的形态），而是置空，让传输层回报「回答生成失败」。
     */
    private RuntimeResult finishAnswer(RuntimeResult result, AgentContext context,
                                       ExecutionProgressListener listener, String raw,
                                       boolean truncated, long start) {
        String answer = clean(raw);
        if (!StringUtils.hasText(answer)) {
            result.setData("");
            notifyQuietly(() -> listener.onAnswerFinished("", true));
            log.warn("作答未产生任何内容: traceId={}", context.getTraceId());
            return result;
        }
        result.setData(answer);
        notifyQuietly(() -> listener.onAnswerFinished(answer, truncated));
        log.info("流式作答完成: 长度={}, truncated={}, 耗时={}ms",
                answer.length(), truncated, System.currentTimeMillis() - start);
        return result;
    }

    private boolean isTruncated(String finishReason) {
        return FINISH_LENGTH.equals(finishReason)
                || SseStreamParser.FINISH_INTERRUPTED.equals(finishReason);
    }

    /**
     * 只做 trim，不做任何标记清理——前端按 markdown 渲染
     */
    private String clean(String content) {
        return content == null ? "" : content.trim();
    }

    private void notifyQuietly(Runnable action) {
        try {
            action.run();
        } catch (Exception e) {
            log.debug("作答进度回调失败，已忽略: {}", e.getMessage());
        }
    }

    private boolean isAvailable() {
        return properties.isEnabled()
                && properties.isAnswerEnabled()
                && StringUtils.hasText(properties.getBaseUrl());
    }

    /**
     * 作答提示词
     * <p>
     * 有工具结果时用「基于数据回答」的规则；空计划时换成「无实时数据」的规则，
     * 强制模型声明未查询、不得编造数值——否则用户会把通用建议当成实测结论。
     *
     * @param hasToolResults 本次执行是否拿到了工具结果
     */
    private String buildSystemPrompt(boolean hasToolResults) {
        if (hasToolResults) {
            return """
                    你是服务器运维助手，基于已经执行完成的结果回答用户。
                    规则：
                    1. 用简体中文、Markdown 输出：可以用小标题、列表、表格、加粗。
                    2. 数值只能来自「执行结果」，不得编造、估算或换算；执行结果里没有的数据，直接说明没有。
                    3. 先给结论和原因，再给可执行的建议；只针对异常项展开，不要把全部指标罗列一遍。
                    4. 「执行结果」只是素材：不要原样粘贴其中的等号分隔线、整段模板文字或代码块，用自己的话重新组织。
                    5. 不要输出 JSON，也不要把上面这些规则再复述一遍。
                    6. 简单问答控制在 300 字以内。
                    """.strip();
        }
        return """
                你是服务器运维助手。本次没有调用任何工具，用户的问题不依赖实时监控数据，请直接用通用知识回答。
                规则：
                1. 第一句必须明确声明「本次未查询实时监控数据，以下为通用说明与建议」，再进入正文。
                2. 不得编造任何具体数值：CPU / 内存 / 磁盘百分比、负载值、IP、服务器名、时间点；
                   引用阈值时要说明这是常见经验值，不要说成「当前实测」。
                3. 如果用户问的是某台服务器的实际情况，说明你没有查到数据，并在结尾用一句话提示：
                   告诉我服务器 ID（如 server-001）和关注的指标，我可以去查。
                4. 用简体中文、Markdown 输出：可以用小标题、列表、加粗；先给结论，再给可执行建议。
                5. 不要套报告模板，不要输出 JSON，也不要把上面这些规则再复述一遍。
                6. 简单问答控制在 300 字以内。
                """.strip();
    }

    private String buildUserPrompt(Agent agent, AgentContext context, String executionResults,
                                   boolean hasToolResults) {
        StringBuilder prompt = new StringBuilder(512);
        prompt.append("Agent 名称: ").append(safe(agent.getName())).append('\n');

        String history = HistoryTextRenderer.render(context.getConversationHistory(),
                properties.getHistoryMaxChars());
        if (StringUtils.hasText(history)) {
            prompt.append("历史对话（帮助理解指代与省略，不要照抄）：\n").append(history).append('\n');
        }

        prompt.append("用户问题: ").append(safe(context.getUserInput())).append('\n');
        // 保留固定标签：段落结构一致，模型不会因为少一段而换一种答法
        if (hasToolResults) {
            prompt.append("执行结果：\n").append(executionResults);
        } else {
            prompt.append("执行结果：本次没有调用任何工具，也没有可用的实时数据。");
        }
        return prompt.toString();
    }

    /**
     * 把每一步的工具输出拼成文本
     * <p>
     * 字符串结果（如报告）原样放入，结构化结果转 JSON；
     * 单步超长时截断，避免多步叠加超出小模型上下文。
     */
    private String formatStepResults(List<PlanStep> steps) {
        if (steps == null || steps.isEmpty()) {
            return "";
        }
        StringJoiner joiner = new StringJoiner("\n");
        for (PlanStep step : steps) {
            if (step == null) {
                continue;
            }
            Object value = step.getResult();
            if (value == null) {
                continue;
            }
            String text = value instanceof String str ? str : toJson(value);
            if (!StringUtils.hasText(text)) {
                continue;
            }
            String label = StringUtils.hasText(step.getAction()) ? step.getAction() : step.getName();
            joiner.add("[" + safe(label) + "]");
            joiner.add(truncate(text));
        }
        return joiner.toString();
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            log.debug("步骤结果序列化失败，改用 toString: {}", e.getMessage());
            return String.valueOf(value);
        }
    }

    private String truncate(String text) {
        if (text.length() <= MAX_STEP_RESULT_CHARS) {
            return text;
        }
        return text.substring(0, MAX_STEP_RESULT_CHARS) + "…（已截断）";
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }

    @Override
    public String getName() {
        return "ResponderNode";
    }
}
