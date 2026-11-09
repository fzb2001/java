package com.example.miniaagent.llm.selector;

import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.llm.LlmClient;
import com.example.miniaagent.llm.LlmProperties;
import com.example.miniaagent.llm.LlmRequest;
import com.example.miniaagent.llm.LlmResponse;
import com.example.miniaagent.tool.RuleToolSelector;
import com.example.miniaagent.tool.ToolSelection;
import com.example.miniaagent.tool.model.ToolMetadata;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * LlmToolSelector 单元测试
 * <p>
 * 覆盖：单候选短路、LLM 正常选择、非法输出回退、开关关闭回退。
 * 全部使用 FakeLlmClient，不依赖网络。
 */
class LlmToolSelectorTest {

    private final List<ToolMetadata> candidates = List.of(
            ToolMetadata.builder().toolId("query-metric")
                    .name("基础指标").description("CPU/内存/磁盘，成本低").permission("DEVICE_READ").build(),
            ToolMetadata.builder().toolId("query-metric-deep")
                    .name("全量指标").description("含负载/网络/采样，适合全面体检").permission("DEVICE_READ").build());

    @Test
    void singleCandidate_shortCircuitsWithoutCall() {
        FakeLlmClient client = new FakeLlmClient("{\"toolId\":\"x\"}");
        LlmToolSelector selector = selector(client, properties(true));

        ToolSelection selection = selector.selectTool("QUERY_METRIC", "metric-analysis",
                List.of(candidates.get(0)), context());

        assertNotNull(selection);
        assertEquals("query-metric", selection.toolId());
        assertEquals(ToolSelection.SOURCE_SINGLE, selection.source());
        assertEquals(0, client.calls, "单候选不应调用模型");
    }

    @Test
    void multipleCandidates_usesLlmChoice() {
        FakeLlmClient client = new FakeLlmClient(
                "{\"toolId\":\"query-metric-deep\",\"reason\":\"用户提到网络和负载\",\"confidence\":0.9}");
        LlmToolSelector selector = selector(client, properties(true));

        ToolSelection selection = selector.selectTool("QUERY_METRIC", "metric-analysis", candidates, context());

        assertEquals(1, client.calls);
        assertEquals("query-metric-deep", selection.toolId());
        assertEquals(ToolSelection.SOURCE_LLM, selection.source());
        assertEquals("用户提到网络和负载", selection.reason());
    }

    @Test
    void invalidToolId_fallsBackToRule() {
        FakeLlmClient client = new FakeLlmClient("{\"toolId\":\"drop-database\",\"reason\":\"恶意输出\"}");
        LlmToolSelector selector = selector(client, properties(true));

        ToolSelection selection = selector.selectTool("QUERY_METRIC", "metric-analysis", candidates, context());

        assertEquals("query-metric", selection.toolId(), "非法 toolId 应回退到规则默认值");
        assertEquals(ToolSelection.SOURCE_FALLBACK, selection.source());
    }

    @Test
    void nonJsonResponse_fallsBackToRule() {
        FakeLlmClient client = new FakeLlmClient("我建议使用深度版");
        LlmToolSelector selector = selector(client, properties(true));

        ToolSelection selection = selector.selectTool("QUERY_METRIC", "metric-analysis", candidates, context());

        assertEquals("query-metric", selection.toolId());
        assertEquals(ToolSelection.SOURCE_FALLBACK, selection.source());
    }

    @Test
    void disabled_usesRuleWithoutCall() {
        FakeLlmClient client = new FakeLlmClient("{\"toolId\":\"query-metric-deep\",\"reason\":\"x\"}");
        LlmToolSelector selector = selector(client, properties(false));

        ToolSelection selection = selector.selectTool("QUERY_METRIC", "metric-analysis", candidates, context());

        assertEquals("query-metric", selection.toolId());
        assertEquals(ToolSelection.SOURCE_RULE, selection.source());
        assertEquals(0, client.calls, "LLM 关闭时不应调用模型");
    }

    private LlmToolSelector selector(LlmClient client, LlmProperties properties) {
        return new LlmToolSelector(client, properties,
                new ToolSelectionParser(new ObjectMapper()), new RuleToolSelector());
    }

    private LlmProperties properties(boolean enabled) {
        LlmProperties properties = new LlmProperties();
        properties.setEnabled(enabled);
        properties.setBaseUrl("http://localhost:1/v1");
        properties.setApiKey("test-key");
        properties.setModel("deepseek-flash");
        properties.setToolSelectionEnabled(true);
        return properties;
    }

    private AgentContext context() {
        AgentContext context = new AgentContext();
        context.setUserInput("帮我全面检查 server-001，重点看网络和负载");
        context.setConversationId("conv-selector");
        return context;
    }

    private static class FakeLlmClient implements LlmClient {

        private final String content;
        private int calls;

        private FakeLlmClient(String content) {
            this.content = content;
        }

        @Override
        public LlmResponse chat(LlmRequest request) {
            calls++;
            return LlmResponse.builder().content(content).model("fake-model").build();
        }
    }
}
