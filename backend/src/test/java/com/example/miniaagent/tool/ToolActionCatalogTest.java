package com.example.miniaagent.tool;

import com.example.miniaagent.planner.port.ActionDescriptor;
import com.example.miniaagent.planner.port.ToolParameter;
import com.example.miniaagent.tool.config.ToolRegistryConfig;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link ToolActionCatalog} 契约归一化测试
 * <p>
 * 这些断言守的是「模型看到的东西是否真实」：参数类型、必填性、产出字段名。
 * 用真实注册配置构造（而不是手工造数据），避免线上注册改了而测试还在测旧形态。
 */
class ToolActionCatalogTest {

    private final ToolActionCatalog catalog = buildCatalog();

    private static ToolActionCatalog buildCatalog() {
        DefaultToolRegistry registry = new DefaultToolRegistry();
        new ToolRegistryConfig(registry).registerDefaultCapabilities();
        return new ToolActionCatalog(registry);
    }

    private Map<String, ActionDescriptor> indexByAction() {
        return catalog.listActions().stream()
                .collect(Collectors.toMap(ActionDescriptor::action, Function.identity()));
    }

    @Test
    void inputParams_areNormalizedFromLegacyText() {
        ToolParameter serverId = indexByAction().get("QUERY_METRIC").inputParams().get("serverId");

        assertNotNull(serverId, "serverId 必须出现在契约里，否则模型不知道该传什么");
        assertEquals("String", serverId.type(), "类型词应被独立抽出");
        assertFalse(serverId.required(), "老写法里的「可选」必须识别为不必填");
        assertEquals("server-001", serverId.example(), "示例值要能被模型直接照抄");
        assertEquals("服务器ID", serverId.description(), "说明里不应残留类型前缀与「可选」括号");
        assertTrue(serverId.scalar(), "String 参数允许直接写字面量");
    }

    @Test
    void objectParam_isRequiredAndNotScalar() {
        ToolParameter metrics = indexByAction().get("ANALYZE_METRIC").inputParams().get("metrics");

        assertNotNull(metrics);
        assertEquals("Object", metrics.type());
        assertTrue(metrics.required(), "没有「可选」字样即为必填");
        assertFalse(metrics.scalar(), "结构型参数必须用 $.outputKey 引用，不能写字面量");
    }

    /**
     * 产出只保留字段名：{@code $.xxx} 指向步骤级 outputKey，
     * 子字段下钻不被 RuntimeData 支持，字段说明对编排没有价值。
     */
    @Test
    void provides_containsFieldNamesOnly() {
        ActionDescriptor analyze = indexByAction().get("ANALYZE_METRIC");

        // Map.of 的迭代顺序不保证，因此只断言集合内容，不断言顺序
        assertEquals(4, analyze.provides().size());
        assertTrue(analyze.provides().containsAll(List.of("level", "issues", "summary", "serverId")));
        assertTrue(analyze.provides().stream().noneMatch(field -> field.contains("，")),
                "产出里不应混入类型说明");
    }

    /**
     * 每个 action 都要自述适用边界，否则模型只能靠描述里的名词猜
     */
    @Test
    void descriptionFields_carryUsageBoundary() {
        ActionDescriptor query = indexByAction().get("QUERY_METRIC");

        assertNotNull(query.whenToUse(), "缺少「何时用」会让模型退回关键词匹配");
        assertNotNull(query.whenNotToUse(), "缺少「何时不用」时同类能力无法区分");
        assertTrue(query.hasInputContract());
    }

    /**
     * 本次改造的验收线：深度版必须是独立、可见、且描述不串味的 action。
     * <p>
     * 折叠时期 {@code QUERY_METRIC} 的描述只保留基础版那句，
     * 而产出取并集又让基础版「宣称」能返回 load1/networkIn——两个方向都是假信息。
     */
    @Test
    void deepQuery_isIndependentAndDoesNotLeakIntoBasic() {
        Map<String, ActionDescriptor> byAction = indexByAction();

        assertEquals(13, byAction.size(),
                "四个能力域共 13 个 action：指标 5、拓扑 3、取证 3、诊断 2");

        ActionDescriptor basic = byAction.get("QUERY_METRIC");
        ActionDescriptor deep = byAction.get("QUERY_METRIC_DEEP");

        assertNotNull(deep, "深度版必须出现在 action 清单里，否则模型不知道能查负载/网络");
        assertTrue(deep.description().contains("网络"), "深度版描述要写明覆盖范围");
        assertFalse(basic.description().contains("网络"), "基础版描述不得宣称能查网络");
        assertTrue(deep.provides().contains("load1"));
        assertFalse(basic.provides().contains("load1"), "基础版不能宣称返回深度版独有字段");
        assertFalse(basic.provides().contains("networkIn"));
    }

    /**
     * 排查链路所需的 action 必须全部可见：模型看不到的动作等于不存在
     */
    @Test
    void troubleshootingActions_areAllVisible() {
        Map<String, ActionDescriptor> byAction = indexByAction();

        for (String action : List.of("TRACE_REQUEST", "QUERY_LOGS", "LIST_ALERTS",
                "QUERY_SERVICE_STATUS", "QUERY_METRIC_TREND",
                "CORRELATE_EVIDENCE", "PLAN_REMEDIATION")) {
            assertNotNull(byAction.get(action), action + " 未出现在 action 清单里");
        }
    }

    /**
     * 诊断类动作的参数必须是结构型（Object），否则模型会尝试写字面量
     */
    @Test
    void diagnosisActions_requireObjectEvidenceParams() {
        ActionDescriptor correlate = indexByAction().get("CORRELATE_EVIDENCE");

        assertNotNull(correlate);
        assertTrue(correlate.hasInputContract(), "关联动作没有参数就等于没有证据入口");
        for (ToolParameter param : correlate.inputParams().values()) {
            assertEquals("Object", param.type(), param.name() + " 应为 Object：证据必须用 $.outputKey 引用");
            assertFalse(param.scalar(), param.name() + " 不应允许字面量");
        }
    }
}
