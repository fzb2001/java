package com.example.miniaagent.llm.planner;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.agent.domain.ConversationTurn;
import com.example.miniaagent.llm.LlmClient;
import com.example.miniaagent.llm.LlmException;
import com.example.miniaagent.llm.LlmProperties;
import com.example.miniaagent.llm.LlmRequest;
import com.example.miniaagent.llm.LlmResponse;
import com.example.miniaagent.llm.LlmUnavailableException;
import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.port.ActionCatalog;
import com.example.miniaagent.planner.port.ActionDescriptor;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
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
        LlmPlanner planner = new LlmPlanner(client, properties(true), parser(), catalog);

        ExecutionPlan plan = planner.generatePlan(agent(), context());

        assertEquals(1, client.calls, "应调用一次 LLM");
        assertEquals(2, plan.getStepCount());
        assertEquals("LLM 计划", plan.getName());
        assertEquals("QUERY_METRIC", plan.getSteps().get(0).getAction());
        assertEquals("report", plan.getSteps().get(1).getOutputKey());
    }

    /**
     * 契约不符是可修复的：把校验错误与上次原文一起回给模型，比直接失败更有价值
     */
    @Test
    void generatePlan_contractViolationThenValid_retrySucceeds() {
        FakeLlmClient client = new FakeLlmClient("抱歉，我无法完成", VALID_JSON);
        LlmPlanner planner = new LlmPlanner(client, properties(true), parser(), catalog);

        ExecutionPlan plan = planner.generatePlan(agent(), context());

        assertEquals(2, client.calls, "契约不符应带错误反馈重试一次");
        assertEquals(2, plan.getStepCount(), "重试成功后应采信这次的计划");

        String retryPrompt = client.lastRequest.getMessages().get(1).getContent();
        assertTrue(retryPrompt.contains("上一次输出不合格"), "重试提示必须说明上次错在哪");
        assertTrue(retryPrompt.contains("抱歉，我无法完成"), "要回显上次原文，模型才知道自己写了什么");
    }

    /**
     * 重试只做一次：模型彻底不可用时不能无限循环，也不能悄悄给个固定计划
     */
    @Test
    void generatePlan_contractViolationTwice_throws() {
        FakeLlmClient client = new FakeLlmClient("第一次坏", "第二次还是坏");
        LlmPlanner planner = new LlmPlanner(client, properties(true), parser(), catalog);

        LlmException e = assertThrows(LlmException.class, () -> planner.generatePlan(agent(), context()));

        assertEquals(2, client.calls, "重试上限是 2 次尝试，不能更少也不能更多");
        assertTrue(e.getMessage().contains("已尝试 2 次"), "错误信息要说明尝试过几次");
    }

    @Test
    void generatePlan_emptySteps_usesEmptyPlanNotFallback() {
        // 关键：模型明确说「不需要工具」时必须采信，不能回退成三步
        FakeLlmClient client = new FakeLlmClient("""
                {"name":"直接回答","goal":"回答用户问题，无需查询服务器数据","steps":[]}
                """);
        LlmPlanner planner = new LlmPlanner(client, properties(true), parser(), catalog);

        ExecutionPlan plan = planner.generatePlan(agent(), context());

        assertEquals(1, client.calls);
        assertEquals(0, plan.getStepCount(), "空计划不能被回退成规则三步");
        assertEquals("直接回答", plan.getName());
    }

    /**
     * 提示词形状的断言已迁到 {@link PromptContractTest}：
     * 那里用真实注册配置构造 catalog，按段落结构断言，不受措辞微调影响。
     * 此处只保留「规划器本身的行为」——调用次数、回退、温度、token 记账。
     */

    @Test
    void generatePlan_usesDeterministicTemperature() {
        // 规划是分类判断：实测 1.5B 在 0.2 下同一句话会时而空计划时而三步，必须固定 0
        FakeLlmClient client = new FakeLlmClient(VALID_JSON);
        LlmProperties properties = properties(true);
        LlmPlanner planner = new LlmPlanner(client, properties, parser(), catalog);

        planner.generatePlan(agent(), context());

        assertEquals(0.0D, client.lastRequest.getTemperature());
        assertEquals(0.2D, properties.getTemperature(), "作答温度不受影响");
    }

    @Test
    void generatePlan_disabled_throwsUnavailableWithoutCalling() {
        FakeLlmClient client = new FakeLlmClient(VALID_JSON);
        LlmProperties disabled = properties(false);
        LlmPlanner planner = new LlmPlanner(client, disabled, parser(), catalog);

        LlmUnavailableException e = assertThrows(LlmUnavailableException.class,
                () -> planner.generatePlan(agent(), context()));

        assertEquals(0, client.calls, "未启用时不应发起网络调用");
        assertTrue(e.getMessage().contains("LLM 未启用"), "错误文案要说清是环境没配好，不是模型答错");
    }

    /**
     * 参数契约必须出现在提示词里，否则模型只能猜参数名（会产出"CPU使用率"这类键）
     */
    @Test
    void generatePlan_promptContainsInputContractAndExample() {
        FakeLlmClient client = new FakeLlmClient(VALID_JSON);
        LlmPlanner planner = new LlmPlanner(client, properties(true), parser(), catalog);

        planner.generatePlan(agent(), context());

        String systemPrompt = client.lastRequest.getMessages().get(0).getContent();
        assertTrue(systemPrompt.contains("输入参数"), "提示词应包含参数契约段落");
        assertTrue(systemPrompt.contains("serverId"), "应展示 QUERY_METRIC 的参数名");
        assertTrue(systemPrompt.contains("metrics"), "应展示下游 action 的参数名");
        assertTrue(systemPrompt.contains("$.serverMetrics"), "应给出完整的 inputMapping 示例");
    }

    /**
     * 模型臆造参数名 → 解析失败 → 重试时要把「可用参数名」喂回去，仍失败则明确抛错。
     * 关键是绝不能产出「能跑但结果错」的计划。
     */
    @Test
    void generatePlan_illegalInputParam_retryThenThrows() {
        String badJson = """
                {"name":"坏计划","steps":[
                  {"name":"查指标","action":"QUERY_METRIC","inputMapping":{"CPU使用率":"$.cpuUsage"},"outputKey":"m"}
                ]}
                """;
        // 只给一个：每次调用都返回同样的坏输出，模拟模型怎么教都不改
        FakeLlmClient client = new FakeLlmClient(badJson);
        LlmPlanner planner = new LlmPlanner(client, properties(true), parser(), catalog);

        LlmException e = assertThrows(LlmException.class, () -> planner.generatePlan(agent(), context()));

        assertEquals(2, client.calls, "应重试一次再放弃");
        assertTrue(e.getMessage().contains("CPU使用率"), "错误信息要指出具体哪个参数名不合法");

        String retryPrompt = client.lastRequest.getMessages().get(1).getContent();
        assertTrue(retryPrompt.contains("serverId"), "重试提示要让模型看到这个 action 真正可用的参数名");
    }

    /**
     * 第二轮请求必须带上第一轮的问答，模型才能理解"那它呢"这类指代
     */
    @Test
    void generatePlan_includesConversationHistory() {
        FakeLlmClient client = new FakeLlmClient(VALID_JSON);
        LlmPlanner planner = new LlmPlanner(client, properties(true), parser(), catalog);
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
        LlmPlanner planner = new LlmPlanner(client, properties(true), parser(), catalog);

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
        LlmPlanner planner = new LlmPlanner(client, properties, parser(), catalog);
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
        LlmPlanner planner = new LlmPlanner(client, properties(true), parser(), catalog);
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

    /**
     * 按顺序返回预设输出；只给一个时每次都返回同一个（模拟稳定行为）
     */
    private static class FakeLlmClient implements LlmClient {

        private final Deque<String> responses;
        private int calls;
        private LlmRequest lastRequest;

        private FakeLlmClient(String... contents) {
            this.responses = new ArrayDeque<>(List.of(contents));
        }

        @Override
        public LlmResponse chat(LlmRequest request) {
            calls++;
            lastRequest = request;
            // 剩余多个时消费一个；只剩一个时重复使用，便于「每次都返回同样的坏输出」这类用例
            String content = responses.size() > 1 ? responses.poll() : responses.peek();
            return LlmResponse.builder()
                    .content(content)
                    .model("fake-model")
                    .finishReason("stop")
                    .build();
        }
    }
}
