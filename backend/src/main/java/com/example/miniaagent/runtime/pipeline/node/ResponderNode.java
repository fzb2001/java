package com.example.miniaagent.runtime.pipeline.node;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.llm.HistoryTextRenderer;
import com.example.miniaagent.llm.LlmClient;
import com.example.miniaagent.llm.LlmMessage;
import com.example.miniaagent.llm.LlmProperties;
import com.example.miniaagent.llm.LlmRequest;
import com.example.miniaagent.llm.LlmResponse;
import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.model.PlanStep;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import com.example.miniaagent.runtime.pipeline.PipelineNode;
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
 * - **插在 Persist 之前**（@Order(3)）：{@code MemoryPersistNode} 落库的 assistant 消息取自
 *   {@code RuntimeResult.data}，只有先作答才能把回答写进会话历史
 * - **报告是否透传交给模型**：prompt 里明确「用户要报告就原样返回」，由模型判断，不加规则开关；
 *   这样「生成报告」和「怎么修复」能用同一套链路
 * - **只引用不编造**：数值必须来自工具结果，报告里的数字不允许被改写或估算
 * - **失败绝不阻断**：未启用 / 执行失败 / 调用异常 / 空输出时保留原始工具输出，行为与改造前一致
 * <p>
 * 符合 AP-007: Node 之间只通过 AgentContext 共享数据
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
     * 报告前缀的最大长度：超过这个长度说明前面是正常内容，不是「生成报告：」这类标签
     */
    private static final int MAX_PREAMBLE_CHARS = 20;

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
        if (plan == null || plan.getSteps() == null || plan.getSteps().isEmpty()) {
            log.debug("无执行步骤，跳过作答");
            return result;
        }

        String executionResults = formatStepResults(plan.getSteps());
        if (!StringUtils.hasText(executionResults)) {
            log.debug("没有工具结果可供作答，保留原始输出");
            return result;
        }

        long start = System.currentTimeMillis();
        try {
            LlmResponse response = llmClient.chat(LlmRequest.builder()
                    .model(properties.getModel())
                    .messages(List.of(
                            LlmMessage.system(buildSystemPrompt()),
                            LlmMessage.user(buildUserPrompt(agent, context, executionResults))))
                    .temperature(properties.getTemperature())
                    .maxTokens(properties.getMaxTokens())
                    .jsonMode(false)
                    .build());

            String answer = response.getContent() == null ? "" : response.getContent().trim();
            if (!StringUtils.hasText(answer)) {
                log.warn("作答为空，保留原始工具输出: traceId={}", context.getTraceId());
                return result;
            }
            // 展示层是纯文本：小模型的「生成报告：」前缀和 ``` 代码围栏都会破坏排版，统一清理
            answer = normalize(stripPreamble(answer));
            result.setData(answer);
            Integer tokens = response.getUsage() != null ? response.getUsage().getTotalTokens() : null;
            log.info("作答完成: model={}, tokens={}, 长度={}, 耗时={}ms",
                    response.getModel(), tokens, answer.length(), System.currentTimeMillis() - start);
            return result;
        } catch (Exception e) {
            // 作答是增强能力：失败时保留工具原始输出，保证演示与 CI 始终有结果
            log.warn("作答失败，保留原始工具输出: traceId={}, error={}", context.getTraceId(), e.getMessage());
            return result;
        }
    }

    private boolean isAvailable() {
        return properties.isEnabled()
                && properties.isAnswerEnabled()
                && StringUtils.hasText(properties.getBaseUrl());
    }

    private String buildSystemPrompt() {
        return "你是服务器运维助手，负责基于已经执行完成的结果回答用户。\n"
                + "规则：\n"
                + "1. 用户明确要求「生成报告 / 巡检 / 体检 / 出一份报告」时，从报告第一行（等号分隔线）开始原样输出，"
                + "不要写「生成报告：」这类前缀，也不要改写、摘要或补充结尾。\n"
                + "2. 用户是在提问或追问（例如「怎么修复」「为什么这么高」「严不严重」）时，直接回答这个问题。\n"
                + "3. 回答必须引用执行结果里的具体服务器与数值（例如「server-003 内存 88%」），"
                + "并且只针对异常项给建议，不要把所有指标都罗列一遍。\n"
                + "4. 只能使用执行结果中出现的数值，不得编造、估算或改写数字；没有的数据就直接说明没有。\n"
                + "5. 纯文本输出：不要 JSON、不要 markdown 代码块、不要复述这些规则。\n"
                + "6. 非报告场景控制在 300 字以内。\n";
    }

    private String buildUserPrompt(Agent agent, AgentContext context, String executionResults) {
        StringBuilder prompt = new StringBuilder(512);
        prompt.append("Agent 名称: ").append(safe(agent.getName())).append('\n');

        String history = HistoryTextRenderer.render(context.getConversationHistory(),
                properties.getHistoryMaxChars());
        if (StringUtils.hasText(history)) {
            prompt.append("历史对话（帮助理解指代与省略，不要照抄）：\n").append(history).append('\n');
        }

        prompt.append("用户问题: ").append(safe(context.getUserInput())).append('\n')
                .append("执行结果：\n").append(executionResults);
        return prompt.toString();
    }

    /**
     * 把每一步的工具输出拼成文本
     * <p>
     * 字符串结果（如报告）原样放入，结构化结果转 JSON；
     * 单步超长时截断，避免多步叠加超出小模型上下文。
     */
    private String formatStepResults(List<PlanStep> steps) {
        StringJoiner joiner = new StringJoiner("\n");
        for (PlanStep step : steps) {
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

    /**
     * 清理展示层不需要的标记
     * <p>
     * 前端是纯文本渲染（保留换行，不解析 markdown）：
     * ``` 围栏、**加粗**、行内 `code` 都会显示成裸符号，这里去掉标记、保留内容。
     */
    private String normalize(String text) {
        return text.replaceAll("(?m)^\\s*```[a-zA-Z]*\\s*$\\n?", "")
                .replace("**", "")
                .replaceAll("`([^`\\n]+)`", "$1")
                .trim();
    }

    /**
     * 去掉报告前的短前缀
     * <p>
     * 小模型即使被要求「原样输出」，也常写成「生成报告：\n\n========== …」，
     * 这会让结构化报告退化成普通文本（前端认不出分隔线）。这里只在报告起始行之前
     * 是很短的标签（≤20 字）时裁掉前缀，其余情况原样保留，避免误伤正常回答。
     *
     * @param answer 模型输出（已 trim）
     * @return 去掉前缀后的文本；不像报告时原样返回
     */
    private String stripPreamble(String answer) {
        String[] lines = answer.split("\n", -1);
        int limit = Math.min(lines.length, 3);
        for (int i = 0; i < limit; i++) {
            if (!lines[i].trim().matches("^={5,}.*={5,}$")) {
                continue;
            }
            if (i == 0) {
                return answer;
            }
            String prefix = String.join(" ", java.util.Arrays.copyOfRange(lines, 0, i)).trim();
            if (prefix.length() > MAX_PREAMBLE_CHARS) {
                return answer;
            }
            return String.join("\n", java.util.Arrays.copyOfRange(lines, i, lines.length)).trim();
        }
        return answer;
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }

    @Override
    public String getName() {
        return "ResponderNode";
    }
}
