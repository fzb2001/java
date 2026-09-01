package com.example.miniaagent.tool;

import com.example.miniaagent.tool.demo.AnalyzeMetricTool;
import com.example.miniaagent.tool.demo.GenerateReportTool;
import com.example.miniaagent.tool.demo.QueryMetricTool;
import com.example.miniaagent.tool.model.Capability;
import com.example.miniaagent.tool.model.CapabilityMetadata;
import com.example.miniaagent.tool.model.ToolMetadata;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * DefaultToolRegistry 单元测试
 * <p>
 * 覆盖：Capability 注册、能力匹配（matchCapabilities）、候选 Tool Metadata、
 * Tool 定位（resolveTool）、hasCapability。
 */
class DefaultToolRegistryTest {

    private DefaultToolRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new DefaultToolRegistry();

        Capability metricAnalysis = new Capability();
        metricAnalysis.setMetadata(CapabilityMetadata.builder()
                .capabilityId("metric-analysis")
                .name("服务器指标分析")
                .description("查询服务器运行指标、分析异常原因并生成文本报告")
                .type("METRIC_ANALYSIS")
                .build());
        metricAnalysis
                .addTool(new QueryMetricTool())
                .addTool(new AnalyzeMetricTool())
                .addTool(new GenerateReportTool());
        registry.registerCapability(metricAnalysis);
    }

    @Test
    void registerAndGetCapability() {
        assertTrue(registry.hasCapability("metric-analysis"));
        assertNotNull(registry.getCapability("metric-analysis"));
        assertEquals("服务器指标分析", registry.getCapability("metric-analysis").getMetadata().getName());
        assertEquals(1, registry.getCapabilities().size());
    }

    @Test
    void matchCapabilities_returnsMatchingCapability() {
        List<CapabilityMetadata> matched = registry.matchCapabilities("QUERY_METRIC");
        assertEquals(1, matched.size());
        assertEquals("metric-analysis", matched.get(0).getCapabilityId());
        // 大小写不敏感
        assertEquals(1, registry.matchCapabilities("query_metric").size());
    }

    @Test
    void matchCapabilities_unknownAction_returnsEmpty() {
        assertTrue(registry.matchCapabilities("NONEXISTENT").isEmpty());
        assertTrue(registry.matchCapabilities(null).isEmpty());
    }

    @Test
    void getToolMetadata_filtersByAction() {
        List<ToolMetadata> queryTools = registry.getToolMetadata("metric-analysis", "QUERY_METRIC");
        assertEquals(1, queryTools.size());
        assertEquals("query-metric", queryTools.get(0).getToolId());

        // action 为 null 时返回该能力下全部 Tool
        assertEquals(3, registry.getToolMetadata("metric-analysis", null).size());
        // 未知能力返回空
        assertTrue(registry.getToolMetadata("unknown", "QUERY_METRIC").isEmpty());
    }

    @Test
    void resolveTool_returnsInstance() {
        Tool tool = registry.resolveTool("metric-analysis", "analyze-metric");
        assertNotNull(tool);
        assertEquals("ANALYZE_METRIC", tool.getAction());
        assertEquals("analyze-metric", tool.getMetadata().getToolId());

        assertNull(registry.resolveTool("metric-analysis", "missing-tool"));
        assertNull(registry.resolveTool("unknown-capability", "query-metric"));
    }
}
