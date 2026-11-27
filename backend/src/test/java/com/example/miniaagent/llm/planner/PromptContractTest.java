package com.example.miniaagent.llm.planner;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.llm.LlmClient;
import com.example.miniaagent.llm.LlmProperties;
import com.example.miniaagent.llm.LlmRequest;
import com.example.miniaagent.llm.LlmResponse;
import com.example.miniaagent.planner.port.ActionCatalog;
import com.example.miniaagent.tool.DefaultToolRegistry;
import com.example.miniaagent.tool.ToolActionCatalog;
import com.example.miniaagent.tool.config.ToolRegistryConfig;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 规划提示词的形状契约
 * <p>
 * 这些断言不检查措辞，只检查<b>结构与能力可见性</b>，因为措辞会反复微调而结构不该变：
 * <ol>
 *   <li>判断段必须在 JSON 模板之前——否则模型会本能照抄 steps 模板</li>
 *   <li>两个查询档位必须同时可见——这正是「模型看不到深度版」那个 bug 的回归防线</li>
 *   <li>关键词清单必须退场——那是人类写的 if-else，不是让模型判断边界</li>
 *   <li>安全默认必须保留——执行链没有「发现缺数据再补一步」的能力</li>
 * </ol>
 * 用真实注册配置构造 catalog，避免提示词里的能力清单与线上实际注册脱节。
 */
class PromptContractTest {

    private static final String SECTION_JUDGE = "【一、判断】";
    private static final String SECTION_OUTPUT = "【二、输出】";
    private static final String SECTION_ACTIONS = "【三、可用的 action】";
    private static final String SECTION_RULES = "【四、步骤规则】";
    private static final String SECTION_EXAMPLES = "【五、示例】";

    private final CapturingLlmClient client = new CapturingLlmClient();

    private String captureSystemPrompt() {
        LlmPlanner planner = new LlmPlanner(client, properties(), new PlanResponseParser(new ObjectMapper()),
                realCatalog());
        // 模型输出无所谓，本测试只关心发出去的那段提示词
        planner.generatePlan(agent(), context());
        return client.lastRequest.getMessages().get(0).getContent();
    }

    private static ActionCatalog realCatalog() {
        DefaultToolRegistry registry = new DefaultToolRegistry();
        new ToolRegistryConfig(registry).registerDefaultCapabilities();
        return new ToolActionCatalog(registry);
    }

    @Test
    void sections_appearInJudgmentFirstOrder() {
        String prompt = captureSystemPrompt();

        int judge = prompt.indexOf(SECTION_JUDGE);
        int output = prompt.indexOf(SECTION_OUTPUT);
        int actions = prompt.indexOf(SECTION_ACTIONS);
        int rules = prompt.indexOf(SECTION_RULES);
        int examples = prompt.indexOf(SECTION_EXAMPLES);

        assertTrue(judge >= 0, "缺少判断段");
        assertTrue(judge < output, "判断段必须在输出格式之前");
        assertTrue(output < actions, "输出格式必须在 action 契约之前");
        assertTrue(actions < rules, "action 契约必须在步骤规则之前");
        assertTrue(rules < examples, "步骤规则必须在示例之前");
    }

    /**
     * 上一版把 JSON 模板放在开头，模型面对「你好」也照模板填了三个步骤。
     * 判断段内不得出现 steps，否则这个坑会重新踩回去。
     */
    @Test
    void judgmentSection_doesNotLeakJsonTemplate() {
        String prompt = captureSystemPrompt();

        String judgment = prompt.substring(prompt.indexOf(SECTION_JUDGE), prompt.indexOf(SECTION_OUTPUT));

        assertFalse(judgment.contains("steps"), "判断段出现 steps 会让模型提前进入填模板模式");
        assertFalse(judgment.contains("{"), "判断段不应出现花括号");
    }

    /**
     * 关键词清单退场：判断依据应该是「数据从哪来」，不是「句子里有没有某个词」
     */
    @Test
    void judgmentSection_hasNoKeywordChecklist() {
        String prompt = captureSystemPrompt();

        assertFalse(prompt.contains("典型情况"), "仍在用「典型情况」枚举，说明判断被写成了词表");
        assertFalse(prompt.contains("问题以「什么是」"), "仍在用字面前缀匹配");
        assertFalse(prompt.contains("「你好」「谢谢」「再见」这类"), "仍在枚举寒暄词");
    }

    /**
     * 判断原则要可自检，而不是给结论清单
     */
    @Test
    void judgmentSection_usesSelfChecksAndKeepsSafeDefault() {
        String prompt = captureSystemPrompt();

        assertTrue(prompt.contains("自检 1"), "缺少数据来源检验");
        assertTrue(prompt.contains("自检 2"), "缺少目标具体性检验");
        assertTrue(prompt.contains("自检 3"), "缺少反事实检验");
        assertTrue(prompt.contains("不确定时选择用工具"),
                "安全默认不能删：漏查会让作答在无数据时硬编，链路没有补查机制");
    }

    /**
     * 本次改造的验收线：深度版必须出现在提示词里，且两档边界要写清
     */
    @Test
    void actions_bothQueryTiersAreVisibleWithBoundaries() {
        String prompt = captureSystemPrompt();

        assertTrue(prompt.contains("QUERY_METRIC"), "基础版缺失");
        assertTrue(prompt.contains("QUERY_METRIC_DEEP"), "深度版对模型不可见，等于没拆");
        assertTrue(prompt.contains("何时用"), "能力缺少适用条件，模型只能靠描述里的名词猜");
        assertTrue(prompt.contains("何时不用"), "能力缺少排除条件，同类能力无法区分");
    }

    /**
     * 空计划示例必须存在且无需工具的三步示例也要有，否则小模型没有可照抄的正例
     */
    @Test
    void examples_coverEmptyAndToolPlans() {
        String prompt = captureSystemPrompt();

        assertTrue(prompt.contains("\"steps\":[]"), "缺少空计划示例，模型不知道怎么写");
        assertTrue(prompt.contains("示例三"), "缺少多步示例");
        assertTrue(prompt.contains("GENERATE_REPORT"), "多步示例要展示完整链路");
    }

    /**
     * 追问必须被算作「需要数据」：承接上文继续查是最容易被判成闲聊的场景
     */
    @Test
    void judgmentSection_treatsFollowUpAsNeedingTools() {
        String prompt = captureSystemPrompt();
        String judgment = prompt.substring(prompt.indexOf(SECTION_JUDGE), prompt.indexOf(SECTION_OUTPUT));

        assertTrue(judgment.contains("那它呢"), "追问要在自检 2 里被明确算作「已确定具体机器」");
        assertTrue(judgment.contains("上文已经确定"), "缺少「承接上文」的判定依据");
    }

    /**
     * 步数由交付物决定，而不是固定走完三步链路
     */
    @Test
    void rules_tieStepCountToDeliverable() {
        String prompt = captureSystemPrompt();

        assertTrue(prompt.contains("只要数据 → 1 步"));
        assertTrue(prompt.contains("查询 + 分析，2 步"));
        assertTrue(prompt.contains("生成报告，3 步"));
    }

    /**
     * 扩容到 13 个 action 后，提示词必须教模型「排查类问题要串多步」，
     * 否则模型仍会停在「查询 + 分析」两步，新增的取证与诊断工具永远不会被选中。
     */
    @Test
    void rules_describeMultiStepTroubleshooting() {
        String prompt = captureSystemPrompt();

        assertTrue(prompt.contains("CORRELATE_EVIDENCE"), "关联动作必须出现在规则里");
        assertTrue(prompt.contains("4-6 步"), "排查类问题的步数区间要写出来");
        assertTrue(prompt.contains("依赖方"), "要说明应用日志与依赖方日志分开放");
        assertTrue(prompt.contains("计划是一次性生成的"), "必须提醒模型读不到上一步返回值，避免写出无法执行的引用");
    }

    /**
     * 复杂排查必须有一个可照抄的完整正例：13 个动作只靠规则描述，小模型很难自己拼出正确链路
     */
    @Test
    void examples_includeFullTroubleshootingChain() {
        String prompt = captureSystemPrompt();

        assertTrue(prompt.contains("示例四"), "缺少复杂排查示例");
        assertTrue(prompt.contains("TRACE_REQUEST"), "示例要展示链路取证");
        assertTrue(prompt.contains("PLAN_REMEDIATION"), "示例要展示处置方案收口");
        assertTrue(prompt.contains("\"logs\":\"$.appLogs\""), "示例要演示证据参数用 $.outputKey 引用");
    }

    private LlmProperties properties() {
        LlmProperties properties = new LlmProperties();
        properties.setEnabled(true);
        properties.setBaseUrl("http://localhost:1/v1");
        properties.setApiKey("test-key");
        properties.setModel("test-model");
        return properties;
    }

    private Agent agent() {
        Agent agent = new Agent();
        agent.setId(1L);
        agent.setName("服务器监控Agent");
        agent.setDescription("分析服务器指标");
        return agent;
    }

    private AgentContext context() {
        AgentContext context = new AgentContext();
        context.setConversationId("conv-prompt");
        context.setUserInput("你好");
        context.setTraceId("trace-prompt");
        return context;
    }

    /**
     * 抓取最后一次请求，返回固定合法计划（内容不影响断言）
     */
    private static class CapturingLlmClient implements LlmClient {

        private LlmRequest lastRequest;

        @Override
        public LlmResponse chat(LlmRequest request) {
            this.lastRequest = request;
            return LlmResponse.builder()
                    .content("{\"name\":\"直接回答\",\"goal\":\"g\",\"steps\":[]}")
                    .model("fake-model")
                    .finishReason("stop")
                    .build();
        }
    }
}
