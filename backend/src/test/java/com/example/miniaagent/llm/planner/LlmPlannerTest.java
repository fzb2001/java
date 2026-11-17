package com.example.miniaagent.llm.planner;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.agent.domain.ConversationTurn;
import com.example.miniaagent.llm.LlmClient;
import com.example.miniaagent.llm.LlmProperties;
import com.example.miniaagent.llm.LlmRequest;
import com.example.miniaagent.llm.LlmResponse;
import com.example.miniaagent.planner.core.DefaultPlanner;
import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.port.ActionCatalog;
import com.example.miniaagent.planner.port.ActionDescriptor;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * LlmPlanner 单元测试
 * <p>
 * 覆盖：正常规划、非法输出回退、未启用时回退且不发起调用。
 * 全部使用 FakeLlmClient，不依赖网络与真实 Key。
 */
class LlmPlannerTest {

    private static final String VALID_JSON = """
            {"name":"LLM 计划","goal":"分析服务器",
             "steps":[
               {"name":"查指标","action":"QUERY_METRIC","outputKey":"serverMetrics"},
               {"name":"出报告","action":"GENERATE_REPORT","inputMapping":{"metrics":"$.serverMetrics"},"outputKey":"report"}
             ]}
            """;

    private final ActionCatalog catalog = () -> List.of(
            ActionDescriptor.legacy("QUERY_METRIC", "查询服务器指标",
                    Map.of("serverId", "String，服务器ID"), Map.of("cpu", "int，CPU使用率%")),
            ActionDescriptor.legacy("ANALYZE_METRIC", "分析指标异常",
                    Map.of("metrics", "Object，QUERY_METRIC 的输出"), Map.of("level", "String，级别")),
            ActionDescriptor.legacy("GENERATE_REPORT", "生成报告",
                    Map.of("metrics", "Object，指标", "analysis", "Object，分析结果"),
                    Map.of("report", "String，报告")));

    @Test
    void generatePlan_validResponse_usesLlmPlan() {
        FakeLlmClient client = new FakeLlmClient(VALID_JSON);
        LlmPlanner planner = new LlmPlanner(client, properties(true), parser(), catalog, new DefaultPlanner());

        ExecutionPlan plan = planner.generatePlan(agent(), context());

        assertEquals(1, client.calls, "应调用一次 LLM");
        assertEquals(2, plan.getStepCount());
        assertEquals("LLM 计划", plan.getName());
        assertEquals("QUERY_METRIC", plan.getSteps().get(0).getAction());
        assertEquals("report", plan.getSteps().get(1).getOutputKey());
    }

    @Test
    void generatePlan_invalidJson_fallsBackToRulePlanner() {
        FakeLlmClient client = new FakeLlmClient("抱歉，我无法完成");
        LlmPlanner planner = new LlmPlanner(client, properties(true), parser(), catalog, new DefaultPlanner());

        ExecutionPlan plan = planner.generatePlan(agent(), context());

        assertEquals(1, client.calls);
        // 规则 Planner 固定三步
        assertEquals(3, plan.getStepCount());
        assertEquals("QUERY_METRIC", plan.getSteps().get(0).getAction());
    }

    @Test
    void generatePlan_emptySteps_usesEmptyPlanNotFallback() {
        // 关键：模型明确说「不需要工具」时必须采信，不能回退成三步
        FakeLlmClient client = new FakeLlmClient("""
                {"name":"直接回答","goal":"回答用户问题，无需查询服务器数据","steps":[]}
                """);
        LlmPlanner planner = new LlmPlanner(client, properties(true), parser(), catalog, new DefaultPlanner());

        ExecutionPlan plan = planner.generatePlan(agent(), context());

        assertEquals(1, client.calls);
        assertEquals(0, plan.getStepCount(), "空计划不能被回退成规则三步");
        assertEquals("直接回答", plan.getName());
    }

    @Test
    void generatePlan_promptContainsNoToolRules() {
        FakeLlmClient client = new FakeLlmClient(VALID_JSON);
        LlmPlanner planner = new LlmPlanner(client, properties(true), parser(), catalog, new DefaultPlanner());

        planner.generatePlan(agent(), context());

        String systemPrompt = client.lastRequest.getMessages().get(0).getContent();
        assertTrue(systemPrompt.contains("不需要工具 → steps 必须是空数组 []"), "必须告诉模型可以不调工具");
        assertTrue(systemPrompt.contains("拿不准时生成步骤"), "必须保留安全默认，避免把一切都判成空计划");
        assertTrue(systemPrompt.contains("承接上文继续查"), "追问属于需要工具的场景");
        assertTrue(systemPrompt.indexOf("第一步：判断") < systemPrompt.indexOf("可用 action 及参数契约"),
                "判断要写在 JSON 模板与 action 契约之前，否则模型会先想着填步骤");
    }

    @Test
    void generatePlan_promptContainsEmptyPlanExample() {
        FakeLlmClient client = new FakeLlmClient(VALID_JSON);
        LlmPlanner planner = new LlmPlanner(client, properties(true), parser(), catalog, new DefaultPlanner());

        planner.generatePlan(agent(), context());

        String systemPrompt = client.lastRequest.getMessages().get(0).getContent();
        assertTrue(systemPrompt.contains("\"steps\":[]"), "缺少可照抄的空计划示例，小模型很难输出正确形态");
        assertTrue(systemPrompt.contains("直接回答"), "示例里要有 name 提示");
    }

    @Test
    void generatePlan_usesDeterministicTemperature() {
        // 规划是分类判断：实测 1.5B 在 0.2 下同一句话会时而空计划时而三步，必须固定 0
        FakeLlmClient client = new FakeLlmClient(VALID_JSON);
        LlmProperties properties = properties(true);
        LlmPlanner planner = new LlmPlanner(client, properties, parser(), catalog, new DefaultPlanner());

        planner.generatePlan(agent(), context());

        assertEquals(0.0D, client.lastRequest.getTemperature());
        assertEquals(0.2D, properties.getTemperature(), "作答温度不受影响");
    }

    @Test
    void generatePlan_disabled_doesNotCallLlm() {
        FakeLlmClient client = new FakeLlmClient(VALID_JSON);
        LlmProperties disabled = properties(false);
        LlmPlanner planner = new LlmPlanner(client, disabled, parser(), catalog, new DefaultPlanner());

        ExecutionPlan plan = planner.generatePlan(agent(), context());

        assertEquals(0, client.calls, "未启用时不应发起网络调用");
        assertEquals(3, plan.getStepCount());
        assertTrue(plan.getSteps().stream().anyMatch(step -> "QUERY_METRIC".equals(step.getAction())));
    }

    /**
     * 参数契约必须出现在提示词里，否则模型只能猜参数名（会产出"CPU使用率"这类键）
     */
    @Test
    void generatePlan_promptContainsInputContractAndExample() {
        FakeLlmClient client = new FakeLlmClient(VALID_JSON);
        LlmPlanner planner = new LlmPlanner(client, properties(true), parser(), catalog, new DefaultPlanner());

        planner.generatePlan(agent(), context());

        String systemPrompt = client.lastRequest.getMessages().get(0).getContent();
        assertTrue(systemPrompt.contains("输入参数"), "提示词应包含参数契约段落");
        assertTrue(systemPrompt.contains("serverId"), "应展示 QUERY_METRIC 的参数名");
        assertTrue(systemPrompt.contains("metrics"), "应展示下游 action 的参数名");
        assertTrue(systemPrompt.contains("$.serverMetrics"), "应给出完整的 inputMapping 示例");
    }

    /**
     * 模型臆造参数名 → 解析失败 → 回退规则计划，避免"能跑但结果是 unknown"
     */
    @Test
    void generatePlan_illegalInputParam_fallsBackToRulePlanner() {
        String badJson = """
                {"name":"坏计划","steps":[
                  {"name":"查指标","action":"QUERY_METRIC","inputMapping":{"CPU使用率":"$.cpuUsage"},"outputKey":"m"}
                ]}
                """;
        FakeLlmClient client = new FakeLlmClient(badJson);
        LlmPlanner planner = new LlmPlanner(client, properties(true), parser(), catalog, new DefaultPlanner());

        ExecutionPlan plan = planner.generatePlan(agent(), context());

        assertEquals(1, client.calls);
        // 回退到规则 Planner：固定三步，且参数名都是真实契约里的
        assertEquals("服务器指标分析计划", plan.getName());
        assertEquals(3, plan.getStepCount());
        assertEquals("$.serverMetrics", plan.getSteps().get(1).getInputMapping().get("metrics"));
    }

    /**
     * 第二轮请求必须带上第一轮的问答，模型才能理解"那它呢"这类指代
     */
    @Test
    void generatePlan_includesConversationHistory() {
        FakeLlmClient client = new FakeLlmClient(VALID_JSON);
        LlmPlanner planner = new LlmPlanner(client, properties(true), parser(), catalog, new DefaultPlanner());
        AgentContext context = context();
        context.setConversationHistory(List.of(
                new ConversationTurn("user", "帮我看看 server-003 的内存"),
                new ConversationTurn("assistant", "内存 88%，WARNING")));
        context.setUserInput("那它的磁盘呢");

        planner.generatePlan(agent(), context);

        String userPrompt = client.lastRequest.getMessages().get(1).getContent();
        assertTrue(userPrompt.contains("历史对话"), "应带历史段落");
        assertTrue(userPrompt.contains("用户: 帮我看看 server-003 的内存"), "应包含上一轮用户消息");
        assertTrue(userPrompt.contains("助手: 内存 88%，WARNING"), "应包含上一轮回答");
        assertTrue(userPrompt.indexOf("历史对话") < userPrompt.indexOf("用户请求"),
                "历史应排在当前请求之前");
    }

    @Test
    void generatePlan_withoutHistory_keepsPromptUnchanged() {
        FakeLlmClient client = new FakeLlmClient(VALID_JSON);
        LlmPlanner planner = new LlmPlanner(client, properties(true), parser(), catalog, new DefaultPlanner());

        planner.generatePlan(agent(), context());

        String userPrompt = client.lastRequest.getMessages().get(1).getContent();
        assertFalse(userPrompt.contains("历史对话"), "无历史时不应出现历史段落（行为与改造前一致）");
    }

    /**
     * 预算不足时保留最近的消息，丢弃最旧的
     */
    @Test
    void generatePlan_historyOverBudget_dropsOldest() {
        FakeLlmClient client = new FakeLlmClient(VALID_JSON);
        LlmProperties properties = properties(true);
        properties.setHistoryMaxChars(40);
        LlmPlanner planner = new LlmPlanner(client, properties, parser(), catalog, new DefaultPlanner());
        AgentContext context = context();
        context.setConversationHistory(List.of(
                new ConversationTurn("user", "很久以前的问题：查一下 server-001 的 CPU"),
                new ConversationTurn("user", "最近的问题：那 server-003 呢")));

        planner.generatePlan(agent(), context);

        String userPrompt = client.lastRequest.getMessages().get(1).getContent();
        assertTrue(userPrompt.contains("最近的问题"), "应保留最新消息");
        assertFalse(userPrompt.contains("很久以前的问题"), "超预算时应丢弃最旧的消息");
    }

    /**
     * 历史只作为用户消息里的一段文本，不能变成 assistant 消息，
     * 否则小模型会模仿散文式回答而破坏"只输出 JSON"的约定
     */
    @Test
    void generatePlan_historyIsNotInjectedAsAssistantMessage() {
        FakeLlmClient client = new FakeLlmClient(VALID_JSON);
        LlmPlanner planner = new LlmPlanner(client, properties(true), parser(), catalog, new DefaultPlanner());
        AgentContext context = context();
        context.setConversationHistory(List.of(
                new ConversationTurn("assistant", "上一轮的报告内容")));

        planner.generatePlan(agent(), context);

        assertTrue(client.lastRequest.getMessages().stream()
                        .noneMatch(message -> "assistant".equals(message.getRole())),
                "不应把历史伪装成 assistant 消息");
    }

    private LlmProperties properties(boolean enabled) {
        LlmProperties properties = new LlmProperties();
        properties.setEnabled(enabled);
        properties.setBaseUrl("http://localhost:1/v1");
        properties.setApiKey("test-key");
        properties.setModel("deepseek-flash");
        properties.setAllowFallback(true);
        return properties;
    }

    private PlanResponseParser parser() {
        return new PlanResponseParser(new ObjectMapper());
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
        context.setConversationId("conv-llm");
        context.setUserInput("帮我分析 server-001 的 CPU 异常");
        context.setTraceId("trace-llm");
        return context;
    }

    private static class FakeLlmClient implements LlmClient {

        private final String content;
        private int calls;
        private LlmRequest lastRequest;

        private FakeLlmClient(String content) {
            this.content = content;
        }

        @Override
        public LlmResponse chat(LlmRequest request) {
            calls++;
            lastRequest = request;
            return LlmResponse.builder()
                    .content(content)
                    .model("fake-model")
                    .finishReason("stop")
                    .build();
        }
    }
}
