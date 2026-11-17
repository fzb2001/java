package com.example.miniaagent.llm;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.llm.planner.LlmPlanner;
import com.example.miniaagent.llm.planner.PlanResponseParser;
import com.example.miniaagent.llm.selector.LlmToolSelector;
import com.example.miniaagent.llm.selector.ToolSelectionParser;
import com.example.miniaagent.planner.core.DefaultPlanner;
import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.port.ActionCatalog;
import com.example.miniaagent.tool.DefaultToolRegistry;
import com.example.miniaagent.tool.RuleToolSelector;
import com.example.miniaagent.tool.ToolActionCatalog;
import com.example.miniaagent.tool.ToolSelection;
import com.example.miniaagent.tool.config.ToolRegistryConfig;
import com.example.miniaagent.tool.model.ToolMetadata;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * LLM 联调冒烟测试（默认跳过）
 * <p>
 * 仅在设置了环境变量 LLM_API_KEY 时执行，用于验证：
 * - 端点连通性与鉴权
 * - OpenAI 兼容响应解析
 * - LlmPlanner 能生成合法计划
 * <p>
 * CI 不注入该变量，因此不会产生网络依赖。
 */
@EnabledIfEnvironmentVariable(named = "LLM_API_KEY", matches = ".+")
class LlmLiveSmokeTest {

    @Test
    void realProvider_canChatAndPlan() {
        String baseUrl = env("LLM_BASE_URL", "http://llm.diswdata.com:9220/zen/v1");
        String model = env("LLM_MODEL", "deepseek-flash");

        LlmProperties properties = new LlmProperties();
        properties.setEnabled(true);
        properties.setBaseUrl(baseUrl);
        properties.setApiKey(System.getenv("LLM_API_KEY"));
        properties.setModel(model);
        properties.setMaxTokens(512);
        properties.setTimeoutMs(30000);
        // 联调时关闭回退：模型输出不合法要暴露出来，而不是被规则 Planner 掩盖
        properties.setAllowFallback(false);

        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(10000);
        requestFactory.setReadTimeout(30000);
        LlmClient client = new OpenAiCompatibleClient(
                RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory).build(),
                properties,
                new ObjectMapper());

        LlmResponse response = client.chat(LlmRequest.builder()
                .model(model)
                .messages(List.of(LlmMessage.user("只输出 JSON，内容为 {\"ok\":true}")))
                .temperature(0.0D)
                .maxTokens(64)
                .build());
        assertNotNull(response.getContent());
        assertFalse(response.getContent().isBlank());

        String preview = response.getContent().replaceAll("\\s+", " ").trim();
        preview = preview.substring(0, Math.min(120, preview.length()));
        System.out.println("LIVE_CHAT model=" + response.getModel()
                + " len=" + response.getContent().length()
                + " preview=" + preview);

        // 直接使用真实注册表 + 适配器，保证联调验证的就是线上契约
        DefaultToolRegistry registry = new DefaultToolRegistry();
        new ToolRegistryConfig(registry).registerDefaultCapabilities();
        ActionCatalog catalog = new ToolActionCatalog(registry);

        LlmPlanner planner = new LlmPlanner(
                client, properties, new PlanResponseParser(new ObjectMapper()),
                catalog, new DefaultPlanner());

        Agent agent = new Agent();
        agent.setId(1L);
        agent.setName("服务器监控Agent");
        agent.setDescription("分析服务器指标异常并生成报告");
        AgentContext context = new AgentContext();
        context.setConversationId("conv-live");
        context.setUserInput("分析 server-001 的 CPU 异常并生成报告");

        ExecutionPlan plan = planner.generatePlan(agent, context);
        assertTrue(plan.getStepCount() > 0);

        System.out.println("LIVE_PLAN model=" + model
                + " steps=" + plan.getStepCount()
                + " name=" + plan.getName()
                + " actions=" + plan.getSteps().stream().map(step -> step.getAction()).toList());
        // 参数契约校验已通过（否则上面会抛异常）：打印实际映射，便于人工确认
        plan.getSteps().forEach(step -> System.out.println("LIVE_STEP " + step.getAction()
                + " inputMapping=" + step.getInputMapping()
                + " outputKey=" + step.getOutputKey()));

        // 真实模型选工具：用测试专用 action 造两个候选，避免暗示产品里还有两个 QUERY_METRIC 实现
        LlmToolSelector toolSelector = new LlmToolSelector(
                client, properties, new ToolSelectionParser(new ObjectMapper()), new RuleToolSelector());
        List<ToolMetadata> candidates = List.of(
                ToolMetadata.builder().toolId("source-basic")
                        .name("基础指标").description("CPU/内存/磁盘，成本低，适合日常巡检")
                        .permission("DEVICE_READ").build(),
                ToolMetadata.builder().toolId("source-full")
                        .name("全量指标").description("CPU/内存/磁盘/负载/网络/进程/采样，适合全面体检")
                        .permission("DEVICE_READ").build());

        context.setUserInput("全面检查 server-001，重点看网络和负载");
        ToolSelection selection = toolSelector.selectTool("METRIC_SOURCE", "metric-analysis", candidates, context);
        assertNotNull(selection);
        assertEquals("llm", selection.source(), "真实模型应完成选择，而不是回退");
        assertTrue(List.of("source-basic", "source-full").contains(selection.toolId()));

        System.out.println("LIVE_TOOL tool=" + selection.toolId()
                + " source=" + selection.source()
                + " reason=" + selection.reason());
    }

    /**
     * 流式冒烟：验证端点确实按 SSE 逐片返回，而不是被我们兜底成一次性响应
     */
    @Test
    void realProvider_canStream() {
        String baseUrl = env("LLM_BASE_URL", "http://llm.diswdata.com:9220/zen/v1");
        String model = env("LLM_MODEL", "deepseek-flash");

        LlmProperties properties = new LlmProperties();
        properties.setEnabled(true);
        properties.setBaseUrl(baseUrl);
        properties.setApiKey(System.getenv("LLM_API_KEY"));
        properties.setModel(model);
        properties.setMaxTokens(128);
        properties.setStreamEnabled(true);
        // Ollama 兼容端点不返回 usage，个别网关不认该字段，联调时关掉更稳
        properties.setStreamIncludeUsage(false);

        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(10000);
        // 读空闲超时：流式下每收到一片就会重置
        requestFactory.setReadTimeout(60000);
        LlmClient client = new OpenAiCompatibleClient(
                RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory).build(),
                properties,
                new ObjectMapper());

        List<String> deltas = new java.util.ArrayList<>();
        long start = System.currentTimeMillis();
        long[] firstAt = {0L};

        LlmResponse response = client.streamChat(LlmRequest.builder()
                        .model(model)
                        .messages(List.of(LlmMessage.user("用一句话说明什么是 CPU 使用率")))
                        .temperature(0.2D)
                        .maxTokens(128)
                        .build(),
                new LlmStreamHandler() {
                    @Override
                    public void onContent(String delta) {
                        if (firstAt[0] == 0L) {
                            firstAt[0] = System.currentTimeMillis() - start;
                        }
                        deltas.add(delta);
                    }
                });

        assertNotNull(response.getContent());
        assertFalse(response.getContent().isBlank());
        assertTrue(deltas.size() > 0, "流式调用应至少收到一片增量");
        assertEquals(String.join("", deltas), response.getContent(), "聚合结果应等于增量拼接");

        System.out.println("LIVE_STREAM model=" + response.getModel()
                + " chunks=" + deltas.size()
                + " len=" + response.getContent().length()
                + " firstChunkAt=" + firstAt[0] + "ms"
                + " total=" + (System.currentTimeMillis() - start) + "ms"
                + " finishReason=" + response.getFinishReason());
    }

    private String env(String key, String defaultValue) {
        String value = System.getenv(key);
        return value == null || value.isBlank() ? defaultValue : value;
    }
}
