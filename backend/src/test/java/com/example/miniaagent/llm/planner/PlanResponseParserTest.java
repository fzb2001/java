package com.example.miniaagent.llm.planner;

import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.model.PlanStatus;
import com.example.miniaagent.planner.model.PlanStepStatus;
import com.example.miniaagent.planner.port.ActionDescriptor;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * PlanResponseParser 单元测试
 * <p>
 * 覆盖：正常 JSON、markdown 包裹、大小写归一、未知 action、空步骤、
 * 参数名不属于 action、取值不是 JsonPath。
 */
class PlanResponseParserTest {

    private final PlanResponseParser parser = new PlanResponseParser(new ObjectMapper());

    private final List<ActionDescriptor> actions = List.of(
            ActionDescriptor.legacy("QUERY_METRIC", "查询服务器指标",
                    Map.of("serverId", "String，服务器ID"), Map.of("cpu", "int，CPU使用率")),
            ActionDescriptor.legacy("ANALYZE_METRIC", "分析指标",
                    Map.of("metrics", "Object，QUERY_METRIC 的输出"), Map.of("level", "String，级别")),
            ActionDescriptor.legacy("GENERATE_REPORT", "生成报告",
                    Map.of("metrics", "Object，指标", "analysis", "Object，分析结果"),
                    Map.of("report", "String，报告")));

    @Test
    void parse_plainJson_buildsPlan() {
        String raw = """
                {"name":"分析计划","goal":"分析CPU",
                 "steps":[
                   {"name":"查指标","action":"QUERY_METRIC","outputKey":"serverMetrics"},
                   {"name":"做分析","action":"ANALYZE_METRIC","inputMapping":{"metrics":"$.serverMetrics"},"outputKey":"analysisResult"}
                 ]}
                """;

        ExecutionPlan plan = parser.parse(raw, actions);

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

        ExecutionPlan plan = parser.parse(raw, actions);

        assertEquals(1, plan.getStepCount());
        // action 统一转大写，避免模型大小写不一致导致匹配失败
        assertEquals("QUERY_METRIC", plan.getSteps().get(0).getAction());
    }

    @Test
    void parse_unknownAction_throws() {
        String raw = "{\"steps\":[{\"name\":\"n\",\"action\":\"DROP_DATABASE\"}]}";

        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> parser.parse(raw, actions));
        assertTrue(e.getMessage().contains("未知 action"));
    }

    @Test
    void parse_emptySteps_yieldsEmptyPlan() {
        // 显式空数组 = 模型声明本次不需要工具，应放行（ADR-009）
        String raw = "{\"name\":\"直接回答\",\"goal\":\"回答用户问题\",\"steps\":[]}";

        ExecutionPlan plan = parser.parse(raw, actions);

        assertEquals(0, plan.getStepCount());
        assertEquals("直接回答", plan.getName());
        assertEquals("回答用户问题", plan.getGoal());
        assertEquals(PlanStatus.CREATED, plan.getStatus());
        assertNotNull(plan.getPlanId());
    }

    @Test
    void parse_missingStepsField_throws() {
        // 字段缺失 = 模型没按契约回答，不能当成「不需要工具」
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> parser.parse("{\"goal\":\"g\"}", actions));
        assertTrue(e.getMessage().contains("缺少 steps"));
    }

    @Test
    void parse_nullSteps_throws() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> parser.parse("{\"goal\":\"g\",\"steps\":null}", actions));
        assertTrue(e.getMessage().contains("缺少 steps"));
    }

    @Test
    void parse_emptyObject_throws() {
        // 乱码/跑偏的兜底：空对象不能被当成正常的空计划
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> parser.parse("{}", actions));
        assertTrue(e.getMessage().contains("缺少 steps"));
    }

    @Test
    void parse_textWithoutJson_throws() {
        assertThrows(IllegalArgumentException.class,
                () -> parser.parse("我不想规划", actions));
    }

    @Test
    void extractJson_stripsSurroundingText() {
        String json = PlanResponseParser.extractJson("prefix {\"a\":1} suffix");
        assertEquals("{\"a\":1}", json);
    }

    /**
     * 真实踩过的坑：模型把参数名写成中文，工具按 serverId 取值只能拿到 null，
     * 计划能跑通但报告全是 unknown，因此在解析阶段就拒绝。
     */
    @Test
    void parse_unknownInputParam_throws() {
        String raw = """
                {"steps":[{"name":"查指标","action":"QUERY_METRIC",
                  "inputMapping":{"CPU使用率":"$.cpuUsage"},"outputKey":"m"}]}
                """;

        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> parser.parse(raw, actions));
        assertTrue(e.getMessage().contains("CPU使用率"));
        assertTrue(e.getMessage().contains("不属于该 action"));
        // 错误信息要能指导修正：带上可用参数
        assertTrue(e.getMessage().contains("serverId"));
    }

    /**
     * 用户明确指定服务器时，模型会写字面量；这是合法用法，必须放行
     */
    @Test
    void parse_literalValueForScalarParam_isAccepted() {
        String raw = """
                {"steps":[{"name":"查指标","action":"QUERY_METRIC",
                  "inputMapping":{"serverId":"server-003"},"outputKey":"m"}]}
                """;

        ExecutionPlan plan = parser.parse(raw, actions);

        assertEquals("server-003", plan.getSteps().get(0).getInputMapping().get("serverId"));
    }

    /**
     * 结构型参数写字面量一定拿不到对象，属于"能跑但结果错"，必须拒绝
     */
    @Test
    void parse_literalValueForObjectParam_throws() {
        String raw = """
                {"steps":[{"name":"做分析","action":"ANALYZE_METRIC",
                  "inputMapping":{"metrics":"上一步的结果"},"outputKey":"a"}]}
                """;

        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> parser.parse(raw, actions));
        assertTrue(e.getMessage().contains("必须用"));
        assertTrue(e.getMessage().contains("$.<outputKey>"));
    }

    /**
     * 能力未声明输入契约时不能误伤：无法判断参数名是否合法，就跳过名称校验
     */
    @Test
    void parse_actionWithoutInputContract_skipsParamCheck() {
        List<ActionDescriptor> noContract = List.of(new ActionDescriptor("QUERY_METRIC", "查询指标"));
        String raw = """
                {"steps":[{"name":"查","action":"QUERY_METRIC",
                  "inputMapping":{"whatever":"$.serverId"},"outputKey":"m"}]}
                """;

        ExecutionPlan plan = parser.parse(raw, noContract);

        assertEquals("whatever", plan.getSteps().get(0).getInputMapping().keySet().iterator().next());
    }

    /**
     * 同一 action 多个实现时契约为并集：深度版独有参数也应被接受
     */
    @Test
    void parse_unionContract_acceptsFieldsFromAnyImplementation() {
        List<ActionDescriptor> union = List.of(ActionDescriptor.legacy("QUERY_METRIC", "查询指标",
                Map.of("serverId", "String"), Map.of("cpu", "int", "load1", "double")));
        String raw = """
                {"steps":[{"name":"查","action":"QUERY_METRIC",
                  "inputMapping":{"serverId":"$.serverId"},"outputKey":"m"}]}
                """;

        ExecutionPlan plan = parser.parse(raw, union);

        assertEquals(1, plan.getStepCount());
    }
}
