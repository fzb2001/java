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
import static org.junit.jupiter.api.Assertions.assertNull;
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
     * 未声明 whenToUse 时不渲染空占位；填了之后由 LlmPlanner 渲染成「何时用」一行
     */
    @Test
    void descriptionFields_areBlankWhenToolDidNotDeclareThem() {
        ActionDescriptor query = indexByAction().get("QUERY_METRIC");

        assertNull(query.whenToUse(), "Tool 未声明时不应编造");
        assertNull(query.whenNotToUse());
        assertTrue(query.hasInputContract());
    }

    /**
     * 阶段 1 契约：两个 query 实现仍折叠为一条 QUERY_METRIC。
     * 拆成独立 action 后本断言改为 4，见阶段 2。
     */
    @Test
    void sameActionFoldsIntoSingleDescriptor() {
        List<ActionDescriptor> actions = catalog.listActions();

        assertEquals(3, actions.size(), "4 个 Tool / 3 个 action");
    }
}
