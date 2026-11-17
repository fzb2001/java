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
 * 历史背景：基础版与深度版曾经共用 QUERY_METRIC，构成选择器的「二选一」决策空间。
 * 但那让规划模型看不到深度版（描述被折叠覆盖），所以两者已拆成独立 action（ADR-010）。
 * <p>
 * 本测试承担两件事：
 * <ul>
 *   <li>确认拆开后每个 action 只剩一个候选——这是选择器 short-circuit、不再多调一次模型的前提</li>
 *   <li>确认「同一 action 多个实现」这套两级解析机制本身仍然可用（用测试专用 action 验证），
 *       否则将来真的需要 L3 选型时没有兜底能力</li>
 * </ul>
 */
class MetricToolSelectionSpaceTest {

    @Test
    void queryActions_eachHasSingleCandidate() {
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

        List<ToolMetadata> basic = registry.getToolMetadata("metric-analysis", "QUERY_METRIC");
        List<ToolMetadata> deep = registry.getToolMetadata("metric-analysis", "QUERY_METRIC_DEEP");

        assertEquals(1, basic.size(), "拆开后基础版候选唯一，选择器走 single 短路");
        assertEquals("query-metric", basic.get(0).getToolId());
        assertEquals(1, deep.size(), "深度版必须是独立 action，否则规划模型看不到它");
        assertEquals("query-metric-deep", deep.get(0).getToolId());
    }

    /**
     * 两级解析的选型空间没有被拆 action 破坏：
     * 只要同一个 action 下注册多个实现，Registry 依然能返回多候选
     */
    @Test
    void selectionSpace_stillSupportedForFutureCapabilities() {
        DefaultToolRegistry registry = new DefaultToolRegistry();
        Capability capability = new Capability();
        capability.setMetadata(CapabilityMetadata.builder()
                .capabilityId("test-space")
                .name("选型空间验证")
                .description("用于验证同一 action 多实现的解析能力")
                .type("TEST")
                .build());
        capability.addTool(fakeTool("METRIC_SOURCE", "source-a"))
                .addTool(fakeTool("METRIC_SOURCE", "source-b"));
        registry.registerCapability(capability);

        List<ToolMetadata> candidates = registry.getToolMetadata("test-space", "METRIC_SOURCE");

        assertEquals(2, candidates.size(), "同一 action 多实现时仍应返回全部候选");
        // 注册顺序决定规则回退默认值
        assertEquals("source-a", candidates.get(0).getToolId());
        assertEquals("source-b", candidates.get(1).getToolId());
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

    private static Tool fakeTool(String action, String toolId) {
        return new Tool() {
            @Override
            public String getAction() {
                return action;
            }

            @Override
            public ToolMetadata getMetadata() {
                return ToolMetadata.builder()
                        .toolId(toolId)
                        .name(toolId)
                        .description("测试用实现 " + toolId)
                        .build();
            }

            @Override
            public Object execute(Map<String, Object> input) {
                return Map.of("source", toolId);
            }
        };
    }
}
