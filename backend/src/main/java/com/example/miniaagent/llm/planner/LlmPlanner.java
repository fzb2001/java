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
import com.example.miniaagent.llm.LlmUnavailableException;
import com.example.miniaagent.planner.core.Planner;
import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.port.ActionCatalog;
import com.example.miniaagent.planner.port.ActionDescriptor;
import com.example.miniaagent.planner.port.ToolParameter;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;

/**
 * 基于 LLM 的规划器
 * <p>
 * 设计要点：
 * - <b>唯一实现</b>：规则 Planner 已移除（ADR-010），模型不可用时明确失败，不做静默降级
 * - 只让模型输出 action 标识，不暴露 Tool 实例（AP-016，见 docs/design/planner.md）
 * - 提示词携带 action 的参数契约，并在解析阶段校验 inputMapping（ADR-006）
 * - 注入 {@link AgentContext#getConversationHistory()}（由 MemoryLoadNode 加载），
 *   让模型理解"那它呢""再查一次"这类省略与指代
 * - 输出必须通过 {@link PlanResponseParser} 的契约校验；不符合时带错误反馈重试一次，
 *   仍失败则抛异常
 * - 「要不要工具」由模型判断：步骤数 0 表示本次不需要数据，由作答节点直接回答（ADR-009）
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

    /**
     * 重试时回显上次输出的长度上限，避免提示词二次膨胀
     */
    private static final int MAX_REPAIR_ECHO_CHARS = 600;

    private final LlmClient llmClient;
    private final LlmProperties properties;
    private final PlanResponseParser responseParser;
    private final ActionCatalog actionCatalog;

    public LlmPlanner(LlmClient llmClient,
                      LlmProperties properties,
                      PlanResponseParser responseParser,
                      ActionCatalog actionCatalog) {
        this.llmClient = llmClient;
        this.properties = properties;
        this.responseParser = responseParser;
        this.actionCatalog = actionCatalog;
    }

    /**
     * 启动期提醒
     * <p>
     * 不做 fail-fast：{@code app.llm.enabled} 默认 false，让它直接启动失败会导致
     * 只想调前端或 DB 的开发者也起不来；而且全仓没有 @SpringBootTest，
     * 这种检查在 CI 里根本触发不到，属于「只在真实部署时炸」的最差位置。
     */
    @PostConstruct
    void warnIfUnavailable() {
        if (!isAvailable()) {
            log.warn("LLM 未启用（app.llm.enabled=false 或 base-url 为空）：所有规划请求都会失败。"
                    + "规则 Planner 已移除，没有回退路径。");
        }
    }

    @Override
    public ExecutionPlan generatePlan(Agent agent, AgentContext context) {
        if (!isAvailable()) {
            throw new LlmUnavailableException("""
                    LLM 未启用，无法规划：规则 Planner 已移除，规划必须由模型完成。
                    请设置 LLM_ENABLED=true 与 LLM_BASE_URL（如 http://localhost:11434/v1）。
                    """.strip());
        }

        List<ActionDescriptor> actions = actionCatalog.listActions();
        if (actions.isEmpty()) {
            throw new LlmException("没有可用的 action：ToolRegistry 为空，模型无从选择");
        }

        String systemPrompt = buildSystemPrompt(actions);
        String userPrompt = buildUserPrompt(agent, context);
        int attempts = Math.max(1, properties.getPlanMaxAttempts());
        IllegalArgumentException lastError = null;

        for (int attempt = 1; attempt <= attempts; attempt++) {
            long start = System.currentTimeMillis();
            // 传输层与响应体解析失败不重试：超时 / 401 / 5xx 几乎都是持续性的，
            // 重试只会让等待时间翻倍（读超时本身可能就有 120s）
            LlmResponse response = llmClient.chat(LlmRequest.builder()
                    .model(properties.getModel())
                    .messages(List.of(
                            LlmMessage.system(systemPrompt),
                            LlmMessage.user(userPrompt)))
                    .temperature(properties.getPlanTemperature())
                    .maxTokens(properties.getMaxTokens())
                    .jsonMode(properties.isJsonMode())
                    .build());

            // 先记账再解析：解析失败也消耗了 token，统计口径应与计费一致
            context.getLlmCallStats().record(response);

            try {
                ExecutionPlan plan = responseParser.parse(response.getContent(), actions);
                Integer tokens = response.getUsage() != null ? response.getUsage().getTotalTokens() : null;
                log.info("LLM 规划完成: model={}, steps={}, 判定={}, tokens={}, 耗时={}ms, attempt={}",
                        response.getModel(), plan.getStepCount(),
                        plan.getStepCount() == 0 ? "直接回答（不调用工具）" : "调用工具",
                        tokens, System.currentTimeMillis() - start, attempt);
                if (plan.getStepCount() == 0) {
                    // 排查「该查没查 / 不该查却查」的唯一线索：记下被判定为空计划的输入
                    log.info("LLM 判定无需工具: traceId={}, 请求=\"{}\"",
                            context.getTraceId(), abbreviate(context.getUserInput(), MAX_LOG_INPUT_CHARS));
                }
                return plan;
            } catch (IllegalArgumentException e) {
                // 契约不符属于「可修复」的错误：模型写了人话、字段名错、多包了一层对象。
                // 把校验错误连同它的原文一起回给模型，比直接失败或换成固定计划更有价值。
                lastError = e;
                if (attempt >= attempts) {
                    break;
                }
                log.warn("规划输出不符合契约，带错误反馈重试: attempt={}/{}, error={}",
                        attempt, attempts, e.getMessage());
                userPrompt = userPrompt + buildRepairHint(response.getContent(), e.getMessage());
            }
        }

        throw new LlmException("LLM 规划失败（已尝试 " + attempts + " 次）: "
                + (lastError == null ? "未知原因" : lastError.getMessage()), lastError);
    }

    @Override
    public String getName() {
        return "LlmPlanner";
    }

    private boolean isAvailable() {
        return properties.isEnabled() && StringUtils.hasText(properties.getBaseUrl());
    }

    /**
     * 重试时追加的修复提示
     * <p>
     * 刻意拼进 user 文本，而不是作为一条 assistant 消息回放：历史对话里踩过的坑是，
     * 小模型看到 assistant 回合会模仿其中的散文风格，进而破坏「只输出 JSON」的契约。
     */
    private String buildRepairHint(String previousOutput, String error) {
        return """

                【上一次输出不合格】%s
                上一次的原文（仅供定位问题，不要照抄）：
                %s
                请只重新输出一个合法的 JSON 对象，字段名必须与上面约定的完全一致，
                不要解释，不要 markdown 代码块。
                """.formatted(error, abbreviate(previousOutput, MAX_REPAIR_ECHO_CHARS));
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
                   · 要“排查原因 / 为什么变慢 / 到底哪里有问题” → 先定位服务，再取链路、日志、趋势，
                     最后用 CORRELATE_EVIDENCE 收口，共 4-6 步。不要只查一份指标就下结论：
                     链路能看出耗时集中在哪一段，日志能看出具体报了什么错，趋势能看出是在恶化还是偶发。
                   · 要“怎么处理 / 给个方案 / 先做什么 / 要不要扩容” → 定位根因后再加 PLAN_REMEDIATION，共 5-7 步。
                   · 既要“完整报告”又要“处置方案” → 再加 GENERATE_REPORT，共 6-8 步。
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
                8. 计划是一次性生成的，过程中读不到上一步的返回值。因此不存在“先看清单再决定查哪台”的步骤：
                   需要机器或服务名时，用用户已给出的名字，或用你在计划里直接写定的字面量。
                9. CORRELATE_EVIDENCE 之前必须至少有 2 类证据，且都用 $.outputKey 引用：
                   · 每个证据参数只能传对应 action 的输出（traces 传 TRACE_REQUEST、logs 传 QUERY_LOGS、
                     trend 传 QUERY_METRIC_TREND、alerts 传 LIST_ALERTS、serviceStatus 传 QUERY_SERVICE_STATUS），
                     传错类型的参数会被工具拒收，等于这一步白跑。
                   · 应用侧日志放 logs，依赖方（数据库/缓存）日志放 dependencyLogs，不要混在同一个参数里。
                   · 计划里没有 TRACE_REQUEST 或 QUERY_LOGS 步骤时，不要生成 PLAN_REMEDIATION：
                     没有证据支撑的处置方案只能靠猜。
                   · PLAN_REMEDIATION 的 rootCause 必须引用 CORRELATE_EVIDENCE 的输出，不要自己编 causeId。

                【五、示例】
                示例一（用户：“你好”）
                {"name":"直接回答","goal":"回应问候，无需读取实时数据","steps":[]}

                示例二（用户：“看看 server-003 现在的内存和 CPU”）
                {"name":"查看服务器状态","goal":"读取 server-003 指标并判断健康状态","steps":[{"name":"查询指标","action":"QUERY_METRIC","inputMapping":{"serverId":"server-003"},"outputKey":"serverMetrics"},{"name":"分析指标","action":"ANALYZE_METRIC","inputMapping":{"metrics":"$.serverMetrics"},"outputKey":"analysisResult"}]}

                示例三（用户：“全面体检 server-001，然后出一份报告”）
                {"name":"服务器全面体检","goal":"读取 server-001 全量指标、分析异常并生成报告","steps":[{"name":"查询全量指标","action":"QUERY_METRIC_DEEP","inputMapping":{"serverId":"server-001"},"outputKey":"serverMetrics"},{"name":"分析指标","action":"ANALYZE_METRIC","inputMapping":{"metrics":"$.serverMetrics"},"outputKey":"analysisResult"},{"name":"生成报告","action":"GENERATE_REPORT","inputMapping":{"metrics":"$.serverMetrics","analysis":"$.analysisResult"},"outputKey":"report"}]}

                示例四（用户：“订单服务最近特别慢，帮我查一下到底为什么，要不要处理”）
                {"name":"订单服务性能排查","goal":"定位订单服务变慢的主因、排除无关告警并给出处置方案","steps":[{"name":"查询服务运行态","action":"QUERY_SERVICE_STATUS","inputMapping":{"service":"order-service"},"outputKey":"serviceStatus"},{"name":"查链路耗时分布","action":"TRACE_REQUEST","inputMapping":{"service":"order-service"},"outputKey":"traces"},{"name":"查应用日志","action":"QUERY_LOGS","inputMapping":{"target":"order-service","level":"ERROR"},"outputKey":"appLogs"},{"name":"查依赖方日志","action":"QUERY_LOGS","inputMapping":{"target":"mysql-primary","level":"WARN"},"outputKey":"dbLogs"},{"name":"查数据库指标趋势","action":"QUERY_METRIC_TREND","inputMapping":{"serverId":"mysql-primary","windowMinutes":"60"},"outputKey":"dbTrend"},{"name":"关联证据定位根因","action":"CORRELATE_EVIDENCE","inputMapping":{"traces":"$.traces","logs":"$.appLogs","dependencyLogs":"$.dbLogs","trend":"$.dbTrend","serviceStatus":"$.serviceStatus"},"outputKey":"correlation"},{"name":"生成处置方案","action":"PLAN_REMEDIATION","inputMapping":{"rootCause":"$.correlation","serviceStatus":"$.serviceStatus"},"outputKey":"remediation"}]}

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
