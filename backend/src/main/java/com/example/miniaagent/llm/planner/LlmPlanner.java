package com.example.miniaagent.llm.planner;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.llm.HistoryTextRenderer;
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
import com.example.miniaagent.planner.port.ToolParameter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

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
     * 日志里展示用户输入的最大长度：目的是判断「这句为什么被判定不需要工具」，不需要全文
     */
    private static final int MAX_LOG_INPUT_CHARS = 40;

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
                    .temperature(properties.getPlanTemperature())
                    .maxTokens(properties.getMaxTokens())
                    .jsonMode(properties.isJsonMode())
                    .build());

            // 先记账再解析：解析失败也消耗了 token，统计口径应与计费一致
            context.getLlmCallStats().record(response);

            // 参数契约随 actions 一起传入，解析阶段据此校验 inputMapping
            ExecutionPlan plan = responseParser.parse(response.getContent(), actions);

            Integer tokens = response.getUsage() != null ? response.getUsage().getTotalTokens() : null;
            log.info("LLM 规划完成: model={}, steps={}, 判定={}, tokens={}, 耗时={}ms",
                    response.getModel(), plan.getStepCount(),
                    plan.getStepCount() == 0 ? "直接回答（不调用工具）" : "调用工具",
                    tokens, System.currentTimeMillis() - start);
            if (plan.getStepCount() == 0) {
                // 排查「该查没查 / 不该查却查」的唯一线索：记下被判定为空计划的输入
                log.info("LLM 判定无需工具: traceId={}, 请求=\"{}\"",
                        context.getTraceId(), abbreviate(context.getUserInput(), MAX_LOG_INPUT_CHARS));
            }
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
        StringBuilder prompt = new StringBuilder(1792);
        // 判断放在最前：小模型对开头和示例最敏感，把「有没有可能不调工具」写在 JSON 模板之前，
        // 否则先看到 "steps":[...] 就会本能地往里填步骤
        prompt.append("你是任务规划器。先判断这次要不要调用工具，再输出 JSON。\n\n")
                .append("【第一步：判断】\n")
                .append("- 不需要工具 → steps 必须是空数组 []。典型情况：\n")
                .append("  · 问题以「什么是」「为什么」「怎么办」「有什么区别」「一般」「怎么理解」开头或在问原理，\n")
                .append("    即使里面出现 CPU、内存、负载这些词，也属于解释概念，不需要工具\n")
                .append("  · 「你好」「谢谢」「再见」这类打招呼、道谢、告别\n")
                .append("  · 问你是谁、你能做什么、你有哪些能力\n")
                .append("  · 与服务器监控无关的问题；只是评价或确认上一条回答\n")
                .append("- 需要工具 → 生成 1-8 个步骤。判断标准是「用户要某台具体机器现在的数据」：\n")
                .append("  · 出现 server-001 这类具体标识，或「这台」「我的服务器」「刚才那台」\n")
                .append("  · 要求查询、巡检、体检、排查、诊断、分析异常、出报告、做对比\n")
                .append("  · 承接上文继续查：那它呢、再看看磁盘、换一台\n")
                .append("- 拿不准时生成步骤：多查一次只是慢，漏查会给错结论。\n\n")
                .append("【第二步：输出 JSON】只输出 JSON，不要 markdown 代码块，不要任何解释。\n")
                .append("不需要工具（steps 写空数组，字段不能省略）：\n")
                .append("{\"name\":\"直接回答\",\"goal\":\"回答用户问题，无需查询服务器数据\",\"steps\":[]}\n")
                .append("需要工具：\n")
                .append("{\"name\":\"计划名称\",\"goal\":\"目标\",\"steps\":[")
                .append("{\"name\":\"步骤名\",\"description\":\"这一步做什么\",")
                .append("\"action\":\"ACTION\",\"inputMapping\":{\"参数名\":\"$.上游outputKey\"},")
                .append("\"outputKey\":\"结果键\"}]}\n\n")
                .append("可用 action 及参数契约（只有需要工具时才用）：\n");
        for (ActionDescriptor action : actions) {
            appendAction(prompt, action);
        }

        prompt.append("\n【步骤规则】\n")
                .append("1. action 只能取上面列出的值\n")
                .append("2. 步骤 1-8 个，按执行顺序排列，每一步都会被实际执行，不要生成多余的步骤\n")
                .append("3. inputMapping 的键必须是该 action「输入参数」中列出的名字，不许翻译成中文、不许自造\n")
                .append("4. inputMapping 的值二选一：\n")
                .append("   - 引用本计划前面步骤的结果：\"$.<outputKey>\"；参数说明以 Object / List 开头的必须用这种\n")
                .append("   - 直接给值：如 \"serverId\":\"server-003\"，仅限 String / 数字这类简单参数\n")
                .append("5. $.xxx 只能指向本计划前面步骤的 outputKey。上一轮的结果不在本次执行的数据里：\n")
                .append("   历史对话中已经确定的事实（如用户上一轮指定的服务器）必须写成字面量，\n")
                .append("   不要写 \"$.serverId\" —— 那样会取不到值并悄悄退回默认服务器\n")
                .append("6. 第一步通常不需要 inputMapping\n")
                .append("7. outputKey 使用英文小驼峰，且不要重复\n")
                .append("\n示例一（用户说「你好」，不需要工具）：\n")
                .append("{\"name\":\"直接回答\",\"goal\":\"回答用户问题，无需查询服务器数据\",\"steps\":[]}\n")
                .append("\n示例二（用户要求分析 server-001 并出报告，需要工具）：\n")
                .append("{\"name\":\"服务器指标分析\",\"goal\":\"分析 server-001 并出报告\",\"steps\":[")
                .append("{\"name\":\"查询指标\",\"action\":\"QUERY_METRIC\",")
                .append("\"inputMapping\":{\"serverId\":\"server-001\"},\"outputKey\":\"serverMetrics\"},")
                .append("{\"name\":\"分析指标\",\"action\":\"ANALYZE_METRIC\",")
                .append("\"inputMapping\":{\"metrics\":\"$.serverMetrics\"},\"outputKey\":\"analysisResult\"},")
                .append("{\"name\":\"生成报告\",\"action\":\"GENERATE_REPORT\",")
                .append("\"inputMapping\":{\"metrics\":\"$.serverMetrics\",\"analysis\":\"$.analysisResult\"},")
                .append("\"outputKey\":\"report\"}]}\n")
                .append("\n再强调一次：只有「不需要工具」时才写 steps: []，其余一律生成步骤。");
        return prompt.toString();
    }

    /**
     * 输出单个 action 的契约
     * <p>
     * 分三块：一句话描述、参数契约、产出字段名。
     * 参数用「名称：类型，可选/必填，说明」而不是括号嵌套，小模型更容易对齐；
     * 产出只列字段名（字段说明对编排无价值，见 {@link ActionDescriptor} 的类注释）。
     */
    private void appendAction(StringBuilder prompt, ActionDescriptor action) {
        prompt.append("- ").append(action.action()).append("：")
                .append(StringUtils.hasText(action.description()) ? action.description() : "无描述")
                .append('\n');
        if (StringUtils.hasText(action.whenToUse())) {
            prompt.append("  何时用：").append(action.whenToUse()).append('\n');
        }
        if (StringUtils.hasText(action.whenNotToUse())) {
            prompt.append("  何时不用：").append(action.whenNotToUse()).append('\n');
        }
        if (action.hasInputContract()) {
            prompt.append("  输入参数：");
            appendParams(prompt, action.inputParams());
        }
        if (!action.provides().isEmpty()) {
            prompt.append("  产出：").append(String.join("、", action.provides())).append('\n');
        }
    }

    private void appendParams(StringBuilder prompt, Map<String, ToolParameter> params) {
        int limit = Math.min(params.size(), MAX_SCHEMA_FIELDS_PER_LINE);
        int index = 0;
        for (ToolParameter param : params.values()) {
            if (index >= limit) {
                prompt.append(" 等 ").append(params.size()).append(" 项");
                break;
            }
            if (index > 0) {
                prompt.append('；');
            }
            prompt.append(param.name()).append('：');
            if (StringUtils.hasText(param.type())) {
                prompt.append(param.type());
            }
            prompt.append(param.required() ? "，必填" : "，可选");
            if (StringUtils.hasText(param.description())) {
                prompt.append("，").append(param.description());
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

        String history = HistoryTextRenderer.render(context.getConversationHistory(),
                properties.getHistoryMaxChars());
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

    private String safe(String value) {
        return value == null ? "" : value;
    }

    private String abbreviate(String text, int maxChars) {
        if (text == null) {
            return "";
        }
        String single = text.replaceAll("\\s+", " ").trim();
        return single.length() <= maxChars ? single : single.substring(0, maxChars) + "…";
    }
}
