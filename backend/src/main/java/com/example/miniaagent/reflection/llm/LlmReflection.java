package com.example.miniaagent.reflection.llm;

import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.llm.LlmClient;
import com.example.miniaagent.llm.LlmMessage;
import com.example.miniaagent.llm.LlmProperties;
import com.example.miniaagent.llm.LlmRequest;
import com.example.miniaagent.llm.LlmResponse;
import com.example.miniaagent.planner.model.PlanStep;
import com.example.miniaagent.reflection.core.ReflectionAction;
import com.example.miniaagent.reflection.core.ReflectionPort;
import com.example.miniaagent.reflection.core.ReflectionRequest;
import com.example.miniaagent.reflection.core.ReflectionVerdict;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Locale;

/**
 * 基于 LLM 的反思实现
 * <p>
 * 输入只有「失败现场」：目标、失败的步骤、当时的工具、错误原文、还能换哪个工具。
 * 输出被严格约束成三个动作之一，解析失败或调用失败一律按 <b>放弃</b> 处理——
 * 反思是可选的增强能力，绝不能因为它的故障让执行链陷入重试循环。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LlmReflection implements ReflectionPort {

    /**
     * 错误原文写进提示词前的截断长度：栈信息动辄几千字，对判断没有帮助
     */
    private static final int MAX_ERROR_CHARS = 500;

    /**
     * 理由长度上限，轨迹里只存一行
     */
    private static final int MAX_REASON_CHARS = 60;

    /**
     * 反思是一次分类判断，200 token 足够；给多了只会让模型开始解释
     */
    private static final int MAX_TOKENS = 200;

    private static final String SYSTEM_PROMPT = """
            你是 Agent 执行链的故障诊断器。某一步执行失败了，你只判断下一步动作，不执行任何动作。
            判断依据是「这个错误是否可恢复」，而不是「重试有没有可能碰巧成功」。
            只输出一个 JSON 对象，不要解释，不要 markdown 代码块。
            """;

    private final LlmClient llmClient;
    private final LlmProperties properties;
    private final ObjectMapper objectMapper;

    @Override
    public ReflectionVerdict decide(ReflectionRequest request, AgentContext context) {
        if (!properties.isEnabled() || !StringUtils.hasText(properties.getBaseUrl())) {
            return ReflectionVerdict.abort("LLM 未启用，无法反思");
        }

        try {
            LlmResponse response = llmClient.chat(LlmRequest.builder()
                    .model(properties.getModel())
                    .messages(List.of(
                            LlmMessage.system(SYSTEM_PROMPT),
                            LlmMessage.user(buildUserPrompt(request))))
                    // 判断类任务固定 0 温度：同一错误在两次执行里得到相反结论，比判错更难查
                    .temperature(0.0D)
                    .maxTokens(MAX_TOKENS)
                    .jsonMode(properties.isJsonMode())
                    .build());

            // 失败也要记账：解析失败同样消耗了 token
            context.getLlmCallStats().record(response);
            return parse(response.getContent());
        } catch (Exception e) {
            log.warn("反思调用失败，按放弃处理: step={}, error={}",
                    request.step() == null ? null : request.step().getStepId(), e.getMessage());
            return ReflectionVerdict.abort("反思调用失败");
        }
    }

    /**
     * 解析模型输出
     * <p>
     * 包成包内可见，便于单测直接覆盖三种动作与各种脏输出。
     *
     * @param content 模型原始输出
     * @return 结论；任何异常输入都返回 ABORT
     */
    ReflectionVerdict parse(String content) {
        if (!StringUtils.hasText(content)) {
            return ReflectionVerdict.abort("反思输出为空");
        }
        try {
            JsonNode node = objectMapper.readTree(extractJson(content));
            String action = node.path("action").asText("").trim().toUpperCase(Locale.ROOT);
            String reason = abbreviateReason(node.path("reason").asText(""));
            String suggested = node.path("suggestedTool").asText("").trim();

            return switch (action) {
                case "RETRY" -> ReflectionVerdict.retry(reason);
                case "SWITCH_TOOL" -> ReflectionVerdict.switchTool(reason,
                        suggested.isEmpty() ? null : suggested);
                case "ABORT" -> ReflectionVerdict.abort(reason);
                default -> ReflectionVerdict.abort("无法识别的反思动作: " + action);
            };
        } catch (Exception e) {
            log.warn("反思输出无法解析，按放弃处理: {}", abbreviate(content));
            return ReflectionVerdict.abort("反思输出解析失败");
        }
    }

    /**
     * 从可能带 markdown 围栏或前后废话的输出里截出 JSON 主体
     */
    private String extractJson(String content) {
        int start = content.indexOf('{');
        int end = content.lastIndexOf('}');
        if (start >= 0 && end > start) {
            return content.substring(start, end + 1);
        }
        return content;
    }

    private String buildUserPrompt(ReflectionRequest request) {
        PlanStep step = request.step();
        StringBuilder prompt = new StringBuilder(1024);

        prompt.append("【任务目标】").append(nullToDash(goalOf(request))).append('\n');
        prompt.append("【失败步骤】第 ").append(request.stepIndex() + 1).append(" 步：")
                .append(nullToDash(step == null ? null : step.getName()))
                .append("（action=").append(nullToDash(step == null ? null : step.getAction())).append("）\n");
        prompt.append("【当前工具】").append(nullToDash(request.toolId())).append('\n');
        prompt.append("【错误信息】").append(abbreviate(request.errorMessage())).append('\n');

        prompt.append("【已完成步骤】\n").append(buildCompletedSteps(request));
        prompt.append("【可换用的工具】")
                .append(request.alternativeToolIds() == null || request.alternativeToolIds().isEmpty()
                        ? "无（该能力域下没有其他实现）"
                        : String.join(", ", request.alternativeToolIds()))
                .append('\n');

        prompt.append("""
                【动作含义】
                - RETRY：错误像瞬时的（超时、连接被拒、限流），同一工具再试一次可能成功
                - SWITCH_TOOL：当前工具本身不可用或不合适，换同能力域下的另一个工具
                - ABORT：输入不合法、缺少参数、权限不足、工具不存在等确定性错误，重试只会重复失败
                【输出格式】{"action":"RETRY|SWITCH_TOOL|ABORT","reason":"不超过40字","suggestedTool":"仅在 SWITCH_TOOL 时给出"}
                """);
        return prompt.toString();
    }

    private String goalOf(ReflectionRequest request) {
        if (request.plan() == null) {
            return null;
        }
        return request.plan().getGoal() != null ? request.plan().getGoal() : request.plan().getName();
    }

    /**
     * 只列失败之前的步骤：后面的还没跑，列出来会让模型误以为已有数据
     */
    private String buildCompletedSteps(ReflectionRequest request) {
        if (request.plan() == null || request.plan().getSteps() == null) {
            return "- 无\n";
        }
        List<PlanStep> steps = request.plan().getSteps();
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < Math.min(request.stepIndex(), steps.size()); i++) {
            PlanStep step = steps.get(i);
            text.append("- ").append(nullToDash(step.getName()))
                    .append("（").append(nullToDash(step.getAction()))
                    .append("）：").append(step.getStatus() == null ? "未知" : step.getStatus().name())
                    .append('\n');
        }
        return text.isEmpty() ? "- 无\n" : text.toString();
    }

    private String nullToDash(String value) {
        return StringUtils.hasText(value) ? value : "-";
    }

    private String abbreviate(String text) {
        if (text == null) {
            return "";
        }
        String singleLine = text.replaceAll("\\s+", " ").trim();
        if (singleLine.length() <= MAX_ERROR_CHARS) {
            return singleLine;
        }
        return singleLine.substring(0, MAX_ERROR_CHARS) + "…";
    }

    /**
     * 理由只占轨迹里的一行，超长会挤掉真正有用的信息
     */
    private String abbreviateReason(String text) {
        if (text == null) {
            return "";
        }
        String singleLine = text.replaceAll("\\s+", " ").trim();
        if (singleLine.length() <= MAX_REASON_CHARS) {
            return singleLine;
        }
        return singleLine.substring(0, MAX_REASON_CHARS) + "…";
    }
}
