package com.example.miniaagent.llm.planner;

import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.model.PlanStatus;
import com.example.miniaagent.planner.model.PlanStepStatus;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * PlanResponseParser 单元测试
 * <p>
 * 覆盖：正常 JSON、markdown 包裹、大小写归一、未知 action、空步骤。
 */
class PlanResponseParserTest {

    private final PlanResponseParser parser = new PlanResponseParser(new ObjectMapper());
    private final Set<String> allowed = Set.of("QUERY_METRIC", "ANALYZE_METRIC", "GENERATE_REPORT");

    @Test
    void parse_plainJson_buildsPlan() {
        String raw = """
                {"name":"分析计划","goal":"分析CPU",
                 "steps":[
                   {"name":"查指标","action":"QUERY_METRIC","outputKey":"serverMetrics"},
                   {"name":"做分析","action":"ANALYZE_METRIC","inputMapping":{"metrics":"$.serverMetrics"},"outputKey":"analysisResult"}
                 ]}
                """;

        ExecutionPlan plan = parser.parse(raw, allowed);

        assertEquals("分析计划", plan.getName());
        assertEquals("分析CPU", plan.getGoal());
        assertEquals(2, plan.getStepCount());
        assertEquals(PlanStatus.CREATED, plan.getStatus());
        assertEquals(PlanStepStatus.PENDING, plan.getSteps().get(0).getStatus());
        assertEquals("serverMetrics", plan.getSteps().get(0).getOutputKey());
        assertEquals("$.serverMetrics", plan.getSteps().get(1).getInputMapping().get("metrics"));
        assertNotNull(plan.getPlanId());
    }

    @Test
    void parse_markdownFencedJson_isTolerated() {
        String raw = """
                这里是计划：
                ```json
                {"goal":"g","steps":[{"name":"n","action":"query_metric","outputKey":"m"}]}
                ```
                请执行。
                """;

        ExecutionPlan plan = parser.parse(raw, allowed);

        assertEquals(1, plan.getStepCount());
        // action 统一转大写，避免模型大小写不一致导致匹配失败
        assertEquals("QUERY_METRIC", plan.getSteps().get(0).getAction());
    }

    @Test
    void parse_unknownAction_throws() {
        String raw = "{\"steps\":[{\"name\":\"n\",\"action\":\"DROP_DATABASE\"}]}";

        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> parser.parse(raw, allowed));
        assertTrue(e.getMessage().contains("未知 action"));
    }

    @Test
    void parse_emptySteps_throws() {
        String raw = "{\"goal\":\"g\",\"steps\":[]}";

        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> parser.parse(raw, allowed));
        assertTrue(e.getMessage().contains("没有 steps"));
    }

    @Test
    void parse_textWithoutJson_throws() {
        assertThrows(IllegalArgumentException.class,
                () -> parser.parse("我不想规划", allowed));
    }

    @Test
    void extractJson_stripsSurroundingText() {
        String json = PlanResponseParser.extractJson("prefix {\"a\":1} suffix");
        assertEquals("{\"a\":1}", json);
    }
}
