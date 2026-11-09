package com.example.miniaagent.tool;

import com.example.miniaagent.tool.demo.QueryMetricDeepTool;
import com.example.miniaagent.tool.demo.QueryMetricTool;
import com.example.miniaagent.tool.model.Capability;
import com.example.miniaagent.tool.model.CapabilityMetadata;
import com.example.miniaagent.tool.model.ToolMetadata;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 指标查询的选择空间测试
 * <p>
 * 验证同一个 QUERY_METRIC 下存在基础/深度两个实现，
 * 且两档输出满足"深度包含基础公共字段"的契约。
 */
class MetricToolSelectionSpaceTest {

    @Test
    @SuppressWarnings("unchecked")
    void queryMetric_hasTwoCandidates_basicFirst() {
        DefaultToolRegistry registry = new DefaultToolRegistry();
        Capability capability = new Capability();
        capability.setMetadata(CapabilityMetadata.builder()
                .capabilityId("metric-analysis")
                .name("服务器指标分析")
                .description("查询与分析服务器指标")
                .type("METRIC_ANALYSIS")
                .build());
        capability.addTool(new QueryMetricTool()).addTool(new QueryMetricDeepTool());
        registry.registerCapability(capability);

        List<ToolMetadata> candidates = registry.getToolMetadata("metric-analysis", "QUERY_METRIC");

        assertEquals(2, candidates.size(), "同一 action 应有两个候选");
        // 注册顺序决定规则回退默认值：基础版在前
        assertEquals("query-metric", candidates.get(0).getToolId());
        assertEquals("query-metric-deep", candidates.get(1).getToolId());
    }

    @Test
    @SuppressWarnings("unchecked")
    void deepTool_returnsSupersetOfBasic() {
        Map<String, Object> basic = (Map<String, Object>) new QueryMetricTool()
                .execute(Map.of("serverId", "server-001"));
        Map<String, Object> deep = (Map<String, Object>) new QueryMetricDeepTool()
                .execute(Map.of("serverId", "server-001"));

        assertTrue(deep.keySet().containsAll(basic.keySet()), "深度版应包含基础版全部公共字段");
        assertEquals(basic.get("cpu"), deep.get("cpu"), "公共字段取值必须一致");
        assertEquals(basic.get("status"), deep.get("status"));
        assertNotNull(deep.get("load1"));
        assertNotNull(deep.get("recentSamples"));
    }
}
