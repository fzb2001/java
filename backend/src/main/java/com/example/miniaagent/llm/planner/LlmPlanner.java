package com.example.miniaagent.llm.planner;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.agent.domain.ConversationTurn;
import com.example.miniaagent.llm.LlmClient;
import com.example.miniaagent.llm.LlmException;
import com.example.miniaagent.llm.LlmMessage;
import com.example.miniaagent.llm.LlmProperties;
import com.example.miniaagent.llm.LlmRequest;
import com.example.miniaagent.llm.LlmResponse;
import com.example.miniaagent.planner.core.Planner;
import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.port.ActionCatalog;
import com.example.miniaagent.planner.port.ActionDescriptor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;

/**
 * 基于 LLM 的规划器
 * <p>
 * 设计要点：
 * - 默认 {@link Primary}，但未启用 / 未配置 / 调用失败时自动回退 {@link com.example.miniaagent.planner.core.DefaultPlanner}
 * - 只让模型输出 action 标识，不暴露 Tool 实例（ADR-004）
 * - 提示词携带 action 的参数契约，并在解析阶段校验 inputMapping（ADR-006）
 * - 注入 {@link AgentContext#getConversationHistory()}（由 MemoryLoadNode 加载），
 *   让模型理解"那它呢""再查一次"这类省略与指代
 * - 输出必须通过 {@link PlanResponseParser} 的契约校验，避免"看起来能跑"的脏计划
 * - 失败绝不阻断执行：保证 Demo 与 CI 在无网络、无 Key 时仍可用
 */
@Slf4j
@Component
@Primary
public class LlmPlanner implements Planner {

    /**
     * 单行展示的 schema 条目上限：深度版输出字段较多，全量塞进提示词会挤占小模型上下文
     */
    private static final int MAX_SCHEMA_FIELDS_PER_LINE = 12;

    /**
     * 单条历史消息的最大字符数：报告动辄数百字，截断只保留开头结论
     */
    private static final int MAX_SINGLE_HISTORY_MESSAGE_CHARS = 200;

    private final LlmClient llmClient;
    private final LlmProperties properties;
    private final PlanResponseParser responseParser;
    private final ActionCatalog actionCatalog;
    private final Planner fallbackPlanner;

    public LlmPlanner(LlmClient llmClient,
                      LlmProperties properties,
                      PlanResponseParser responseParser,
                      ActionCatalog actionCatalog,
                      @Qualifier("defaultPlanner") Planner fallbackPlanner) {
        this.llmClient = llmClient;
        this.properties = properties;
        this.responseParser = responseParser;
        this.actionCatalog = actionCatalog;
        this.fallbackPlanner = fallbackPlanner;
    }

    @Override
    public ExecutionPlan generatePlan(Agent agent, AgentContext context) {
        if (!isAvailable()) {
            if (!properties.isAllowFallback()) {
                throw new LlmException("LLM 未启用或未配置 base-url");
            }
            log.debug("LLM 未启用，使用规则 Planner");
            return fallbackPlanner.generatePlan(agent, context);
        }

        List<ActionDescriptor> actions = actionCatalog.listActions();
        if (actions.isEmpty()) {
            return fallback(agent, context, "没有可用的 action");
        }

        long start = System.currentTimeMillis();
        try {
            LlmResponse response = llmClient.chat(LlmRequest.builder()
                    .model(properties.getModel())
                    .messages(List.of(
                            LlmMessage.system(buildSystemPrompt(actions)),
                            LlmMessage.user(buildUserPrompt(agent, context))))
                    .temperature(properties.getTemperature())
                    .maxTokens(properties.getMaxTokens())
                    .jsonMode(properties.isJsonMode())
                    .build());

            // 参数契约随 actions 一起传入，解析阶段据此校验 inputMapping
            ExecutionPlan plan = responseParser.parse(response.getContent(), actions);

            Integer tokens = response.getUsage() != null ? response.getUsage().getTotalTokens() : null;
            log.info("LLM 规划完成: model={}, steps={}, tokens={}, 耗时={}ms",
                    response.getModel(), plan.getStepCount(), tokens, System.currentTimeMillis() - start);
            return plan;
        } catch (Exception e) {
            if (!properties.isAllowFallback()) {
                if (e instanceof LlmException llmException) {
                    throw llmException;
                }
                throw new LlmException("LLM 规划失败: " + e.getMessage(), e);
            }
            return fallback(agent, context, e.getMessage());
        }
    }

    @Override
    public String getName() {
        return "LlmPlanner";
    }

    private boolean isAvailable() {
        return properties.isEnabled() && StringUtils.hasText(properties.getBaseUrl());
    }

    private ExecutionPlan fallback(Agent agent, AgentContext context, String reason) {
        log.warn("LLM 规划不可用，回退规则 Planner: {}", reason);
        return fallbackPlanner.generatePlan(agent, context);
    }

    private String buildSystemPrompt(List<ActionDescriptor> actions) {
        StringBuilder prompt = new StringBuilder(1024);
        prompt.append("你是任务规划器。根据用户请求和可用能力生成执行计划。\n")
                .append("只输出 JSON，不要 markdown 代码块，不要任何解释。\n\n")
                .append("JSON 结构：\n")
                .append("{\"name\":\"计划名称\",\"goal\":\"目标\",\"steps\":[")
                .append("{\"name\":\"步骤名\",\"description\":\"这一步做什么\",")
                .append("\"action\":\"ACTION\",\"inputMapping\":{\"参数名\":\"$.上游outputKey\"},")
                .append("\"outputKey\":\"结果键\"}]}\n\n")
                .append("可用 action 及参数契约：\n");
        for (ActionDescriptor action : actions) {
            appendAction(prompt, action);
        }

        prompt.append("\n规则：\n")
                .append("1. action 只能取上面列出的值\n")
                .append("2. 步骤数量 1-8 个，按执行顺序排列，每一步都会被实际执行，不要生成多余的步骤\n")
                .append("3. inputMapping 的键必须是该 action「输入参数」中列出的名字，不许翻译成中文、不许自造\n")
                .append("4. inputMapping 的值二选一：\n")
                .append("   - 引用前面步骤的结果：\"$.<outputKey>\"；参数说明以 Object / List 开头的必须用这种\n")
                .append("   - 直接给值：如 \"serverId\":\"server-001\"，仅限 String / 数字这类简单参数，且用户明确提到时才写\n")
                .append("5. 第一步通常不需要 inputMapping\n")
                .append("6. outputKey 使用英文小驼峰，且不要重复\n")
                .append("\n示例（用户要求分析 server-001 并出报告）：\n")
                .append("{\"name\":\"服务器指标分析\",\"goal\":\"分析 server-001 并出报告\",\"steps\":[")
                .append("{\"name\":\"查询指标\",\"action\":\"QUERY_METRIC\",")
                .append("\"inputMapping\":{\"serverId\":\"server-001\"},\"outputKey\":\"serverMetrics\"},")
                .append("{\"name\":\"分析指标\",\"action\":\"ANALYZE_METRIC\",")
                .append("\"inputMapping\":{\"metrics\":\"$.serverMetrics\"},\"outputKey\":\"analysisResult\"},")
                .append("{\"name\":\"生成报告\",\"action\":\"GENERATE_REPORT\",")
                .append("\"inputMapping\":{\"metrics\":\"$.serverMetrics\",\"analysis\":\"$.analysisResult\"},")
                .append("\"outputKey\":\"report\"}]}");
        return prompt.toString();
    }

    /**
     * 输出单个 action 的契约
     * <p>
     * 输出字段过多时截断，避免小模型上下文被撑爆（深度版有十余个字段）。
     */
    private void appendAction(StringBuilder prompt, ActionDescriptor action) {
        prompt.append("- ").append(action.action()).append("：")
                .append(StringUtils.hasText(action.description()) ? action.description() : "无描述")
                .append('\n');
        if (action.hasInputContract()) {
            prompt.append("  输入参数：");
            appendSchemaEntries(prompt, action.inputParams());
        }
        if (!action.outputFields().isEmpty()) {
            prompt.append("  输出字段：");
            appendSchemaEntries(prompt, action.outputFields());
        }
    }

    private void appendSchemaEntries(StringBuilder prompt, Map<String, String> schema) {
        int limit = Math.min(schema.size(), MAX_SCHEMA_FIELDS_PER_LINE);
        int index = 0;
        for (Map.Entry<String, String> entry : schema.entrySet()) {
            if (index >= limit) {
                prompt.append(" 等 ").append(schema.size()).append(" 项");
                break;
            }
            if (index > 0) {
                prompt.append('；');
            }
            prompt.append(entry.getKey());
            if (StringUtils.hasText(entry.getValue())) {
                prompt.append('（').append(entry.getValue()).append('）');
            }
            index++;
        }
        prompt.append('\n');
    }

    private String buildUserPrompt(Agent agent, AgentContext context) {
        StringBuilder prompt = new StringBuilder(256);
        prompt.append("Agent 名称: ").append(safe(agent.getName())).append('\n')
                .append("Agent 描述: ").append(safe(agent.getDescription())).append('\n')
                .append("系统提示词: ").append(safe(agent.getSystemPrompt())).append('\n');

        String history = formatHistory(context.getConversationHistory(), properties.getHistoryMaxChars());
        if (StringUtils.hasText(history)) {
            prompt.append("历史对话（帮助理解指代与省略，不要直接回复这些内容）：\n")
                    .append(history).append('\n');
        }

        prompt.append("用户请求: ").append(safe(context.getUserInput())).append('\n');
        if (context.getVariables() != null && !context.getVariables().isEmpty()) {
            prompt.append("额外变量: ").append(context.getVariables()).append('\n');
        }
        return prompt.toString();
    }

    /**
     * 渲染历史对话
     * <p>
     * 两个取舍：
     * - **不塞成 assistant 消息**：历史里的 assistant 是散文式报告，放进消息列表会让小模型
     *   模仿它而破坏"只输出 JSON"的约定，因此只作为用户消息里的一段文本。
     * - **从最新往回取**：预算不够时优先保留最近几轮，再恢复正序，保证"刚才说了什么"一定在。
     *
     * @param history  会话历史（时间正序）
     * @param maxChars 字符预算，<=0 表示不带历史
     * @return 形如 "用户: …\n助手: …" 的文本；无内容时返回空串
     */
    private String formatHistory(List<ConversationTurn> history, int maxChars) {
        if (history == null || history.isEmpty() || maxChars <= 0) {
            return "";
        }
        Deque<String> lines = new ArrayDeque<>();
        int used = 0;
        for (int i = history.size() - 1; i >= 0; i--) {
            ConversationTurn turn = history.get(i);
            if (turn == null || !StringUtils.hasText(turn.content())) {
                continue;
            }
            String line = roleLabel(turn.role()) + ": " + clip(turn.content());
            if (used + line.length() > maxChars && !lines.isEmpty()) {
                break;
            }
            lines.addFirst(line);
            used += line.length() + 1;
        }
        return String.join("\n", lines);
    }

    private String roleLabel(String role) {
        if ("user".equalsIgnoreCase(role)) {
            return "用户";
        }
        if ("assistant".equalsIgnoreCase(role)) {
            return "助手";
        }
        return role == null ? "未知" : role;
    }

    /**
     * 单条消息压成一行并截断：报告里的换行与缩进对规划没有价值，只会浪费预算
     */
    private String clip(String content) {
        String text = content.replaceAll("\\s+", " ").trim();
        if (text.length() <= MAX_SINGLE_HISTORY_MESSAGE_CHARS) {
            return text;
        }
        return text.substring(0, MAX_SINGLE_HISTORY_MESSAGE_CHARS) + "…";
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }
}
