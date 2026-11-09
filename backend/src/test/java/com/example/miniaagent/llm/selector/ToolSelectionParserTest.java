package com.example.miniaagent.llm.selector;

import com.example.miniaagent.tool.model.ToolMetadata;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ToolSelectionParser 单元测试
 * <p>
 * 覆盖：合法输出、markdown 包裹、toolId 不在候选内、非 JSON。
 */
class ToolSelectionParserTest {

    private final ToolSelectionParser parser = new ToolSelectionParser(new ObjectMapper());
    private final List<ToolMetadata> candidates = List.of(
            ToolMetadata.builder().toolId("query-metric").name("基础").build(),
            ToolMetadata.builder().toolId("query-metric-deep").name("深度").build());

    @Test
    void parse_validJson_returnsSelection() {
        var selection = parser.parse("{\"toolId\":\"query-metric-deep\",\"reason\":\"需要网络指标\"}", candidates);

        assertEquals("query-metric-deep", selection.toolId());
        assertEquals("需要网络指标", selection.reason());
    }

    @Test
    void parse_markdownFenced_isTolerated() {
        String raw = "```json\n{\"toolId\":\"query-metric\",\"reason\":\"日常巡检\"}\n```";

        assertEquals("query-metric", parser.parse(raw, candidates).toolId());
    }

    @Test
    void parse_toolIdNotInCandidates_throws() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> parser.parse("{\"toolId\":\"other-tool\"}", candidates));
        assertTrue(e.getMessage().contains("不在候选内"));
    }

    @Test
    void parse_nonJson_throws() {
        assertThrows(IllegalArgumentException.class,
                () -> parser.parse("我觉得深度版更好", candidates));
    }
}
