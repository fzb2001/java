package com.example.miniaagent.tool;

import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.tool.model.CapabilityMetadata;
import com.example.miniaagent.tool.model.ToolMetadata;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * RuleToolSelector 单元测试（V1 规则选择器，LLM 选择器的占位）
 * <p>
 * 覆盖：候选为空返回 null、有候选取第一个（两阶段选择）。
 */
class RuleToolSelectorTest {

    private final RuleToolSelector selector = new RuleToolSelector();
    private final AgentContext context = new AgentContext();

    private CapabilityMetadata cap(String id) {
        return CapabilityMetadata.builder().capabilityId(id).name("能力-" + id).build();
    }

    private ToolMetadata tool(String id) {
        return ToolMetadata.builder().toolId(id).name("工具-" + id).build();
    }

    @Test
    void selectCapability_emptyCandidates_returnsNull() {
        assertNull(selector.selectCapability("QUERY_METRIC", List.of(), context));
        assertNull(selector.selectCapability("QUERY_METRIC", null, context));
    }

    @Test
    void selectCapability_singleOrMultiple_takesFirst() {
        assertEquals("metric-analysis",
                selector.selectCapability("QUERY_METRIC", List.of(cap("metric-analysis")), context));
        // 多个候选：V1 规则取第一个（未来 LLM 依据描述选择）
        assertEquals("first",
                selector.selectCapability("X", List.of(cap("first"), cap("second")), context));
    }

    @Test
    void selectTool_emptyCandidates_returnsNull() {
        assertNull(selector.selectTool("QUERY_METRIC", "metric-analysis", List.of(), context));
    }

    @Test
    void selectTool_takesFirst() {
        ToolSelection selection = selector.selectTool("QUERY_METRIC", "metric-analysis",
                List.of(tool("query-metric"), tool("snmp-query")), context);

        assertNotNull(selection);
        assertEquals("query-metric", selection.toolId());
        assertEquals(ToolSelection.SOURCE_RULE, selection.source());
        assertNotNull(selection.reason());
    }
}
