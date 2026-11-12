package com.example.miniaagent.llm.planner;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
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
            new ActionDescriptor("QUERY_METRIC", "查询服务器指标",
                    Map.of("serverId", "String，服务器ID"), Map.of("cpu", "int，CPU使用率%")),
            new ActionDescriptor("ANALYZE_METRIC", "分析指标异常",
                    Map.of("metrics", "Object，QUERY_METRIC 的输出"), Map.of("level", "String，级别")),
            new ActionDescriptor("GENERATE_REPORT", "生成报告",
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
