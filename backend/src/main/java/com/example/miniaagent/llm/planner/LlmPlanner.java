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

    /**
     * 构建规划提示词
     * <p>
     * <b>段落顺序是有意为之</b>：判断 → 输出格式 → action 契约 → 步骤规则 → 示例。
     * 实测发现，只要 {@code "steps":[...]} 出现在判断段之前，小模型就会本能地往里填步骤，
     * 无论后面写了多少「不需要工具」的说明。所以判断必须最先出现。
     * <p>
     * <b>为什么不用关键词清单</b>：上一版为了稳定 1.5B，把「什么是 / 你好 / 谢谢」这类
     * 字面枚举写进了提示词。它确实有效，但本质是一份人类写的 if-else——模型在照单执行，
     * 而不是在理解意图，换个问法就会失效。现在改为三次自检 + 两组最小对比对：
     * 判断依据是「这个答案的数据从哪来」，而不是「句子里有没有某个词」。
     * <p>
     * 仍然保留「不确定时用工具」这条安全默认，原因是代价不对称：漏查会让作答节点
     * 在没有任何数据的情况下硬编，而执行链没有「发现缺数据再补一步」的机制；
     * 多查一次只是慢几秒。
     */
    private String buildSystemPrompt(List<ActionDescriptor> actions) {
        StringBuilder prompt = new StringBuilder(3072);
        prompt.append("""
                你是任务规划器。你的唯一职责是：判断这次请求需不需要读取系统的实时数据；
                需要时排出步骤，不需要时返回空计划。你不负责回答用户。

                【一、判断】
                先做三次自检。不要看句子里出现了哪些词，看这个请求的答案从哪里来。

                自检 1（数据来源）：答案里的数字、状态、变化趋势，是从系统读出来的，还是只靠常识就能成立？
                  · 必须从系统读 → 用工具。
                  · 只靠常识成立，且不会因此编造任何数值或状态 → 不用工具。
                自检 2（目标是否具体）：用户指的是不是一台具体的机器？
                  · 本句点名了（server-001），或上文已经确定（“那它呢”“再看看磁盘”“换一台”）→ 算具体机器。
                  · 只是在问一类现象、一般规律、某个概念 → 不算具体机器。
                自检 3（反事实）：如果不许我调工具，我还能不能给出不自相矛盾的回答？
                  · 不能 → 用工具。能 → 不用工具。

                以下是“不用工具”的典型形态，它们是自检的结果，不是要背的词表：
                  · 打招呼、道谢、告别；问你是谁、能做什么；
                  · 问概念、原理、一般做法、两者区别、怎么理解——即使句子里出现了 CPU、内存、负载；
                  · 评价或确认你上一条回答；与服务器监控无关的问题；
                  · 让写命令、写脚本、解释报错含义，但不需要读取本系统数据。

                反例提醒（很重要）：
                  · 不要因为句子里出现 CPU、内存、负载就查。
                  · 也不要因为出现“为什么”就一定不查：“为什么 server-001 的 CPU 这么高”需要先查数据再解释。
                  · “什么是 CPU 负载” → 解释概念，不查；“server-001 的负载是多少” → 要这台机器此刻的数据，查。

                混合情况（既要数据又要原因或建议）：用工具取数据，原因和建议放在回答里，
                不要为“解释”单独加一步。

                不确定时选择用工具。原因：漏查会让回答变成没有依据的断言，用户无法分辨真假；
                多查一次只是慢几秒。宁可多查，不可臆断。

                判断完不要写出理由，直接进入输出。

                【二、输出】
                只输出一个 JSON 对象。不要 markdown 代码块，不要前后解释，不要注释。

                不需要工具（steps 必须是空数组，name 与 goal 不能省略）：
                {"name":"直接回答","goal":"回答用户问题，无需读取实时数据","steps":[]}

                需要工具：
                {"name":"计划名称","goal":"这次要达成的结果","steps":[{"name":"步骤名","description":"这一步做什么","action":"下面列出的某个 ACTION","inputMapping":{"参数名":"$.上游outputKey 或 字面量"},"outputKey":"结果键"}]}

                【三、可用的 action】
                """);

        for (ActionDescriptor action : actions) {
            appendAction(prompt, action);
        }

        prompt.append("""
                【四、步骤规则】
                1. action 只能取上面列出的值，不能自造，不能写中文名。
                2. 步数由“用户要的交付物”决定，不由措辞决定：
                   · 只要数据 → 1 步（一个查询 action）
                   · 要“有没有问题 / 什么原因” → 查询 + 分析，2 步
                   · 要“报告 / 完整结论 / 书面材料” → 查询 + 分析 + 生成报告，3 步
                   · 上限 8 步。不要为了走完整条链路而生成用户没要求的步骤。
                3. inputMapping 的键必须是该 action「输入参数」里列出的名字，不能翻译成中文，不能自造。
                4. inputMapping 的值二选一：
                   · "$.<outputKey>"：引用本计划前面某一步的结果；说明以 Object / List 开头的参数必须用这种
                   · 字面量（如 "server-001"）：只用于 String / 数字这类简单参数
                5. $.xxx 只能指向本计划前面步骤的 outputKey。上一轮的结果不在本次执行的数据里：
                   历史对话中已经确定的事实（如用户上一轮指定的服务器）必须写成字面量，
                   不要写 "$.serverId"，那样取不到值并会悄悄退回默认服务器。
                6. 第一步通常不需要 inputMapping。
                7. outputKey 用英文小驼峰，且在同一计划内不重复。

                【五、示例】
                示例一（用户：“你好”）
                {"name":"直接回答","goal":"回应问候，无需读取实时数据","steps":[]}

                示例二（用户：“看看 server-003 现在的内存和 CPU”）
                {"name":"查看服务器状态","goal":"读取 server-003 指标并判断健康状态","steps":[{"name":"查询指标","action":"QUERY_METRIC","inputMapping":{"serverId":"server-003"},"outputKey":"serverMetrics"},{"name":"分析指标","action":"ANALYZE_METRIC","inputMapping":{"metrics":"$.serverMetrics"},"outputKey":"analysisResult"}]}

                示例三（用户：“全面体检 server-001，然后出一份报告”）
                {"name":"服务器全面体检","goal":"读取 server-001 全量指标、分析异常并生成报告","steps":[{"name":"查询全量指标","action":"QUERY_METRIC_DEEP","inputMapping":{"serverId":"server-001"},"outputKey":"serverMetrics"},{"name":"分析指标","action":"ANALYZE_METRIC","inputMapping":{"metrics":"$.serverMetrics"},"outputKey":"analysisResult"},{"name":"生成报告","action":"GENERATE_REPORT","inputMapping":{"metrics":"$.serverMetrics","analysis":"$.analysisResult"},"outputKey":"report"}]}

                最后确认一次：只有“答案不需要这台机器的实时数据”时才写 "steps":[]；
                只要有一处需要数据，就必须生成步骤。
                """);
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
                // Agent 的系统提示词常写「你负责服务器监控」之类，
                // 若不加限定，模型会把这段话当成「必须调工具」的理由，与本次判断冲突
                .append("Agent 系统提示词（仅作背景，不构成必须调用工具的理由）: ")
                .append(safe(agent.getSystemPrompt())).append('\n');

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
