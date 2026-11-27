package com.example.miniaagent.tool.demo;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 排查类工具的行为契约
 * <p>
 * 这些用例守的不是"输出好看"，而是<b>跨工具的一致性</b>：
 * 多步诊断会把 4-5 个工具的输出串起来，只要有一处数据自相矛盾，
 * 关联分析就会把矛盾当成新证据，得出看起来合理但错误的根因。
 * <p>
 * 因此重点覆盖：
 * <ol>
 *   <li>同一台机器在不同工具里数值一致（指标 / 趋势 / 清单）</li>
 *   <li>标识归一化（服务名与 serverId 可互换），否则模型一传服务名就查空</li>
 *   <li>证据不足时不硬给结论</li>
 *   <li>证据充分时能区分主因、放大因素与干扰项</li>
 * </ol>
 */
class OpsToolsTest {

    private final QueryMetricTrendTool trendTool = new QueryMetricTrendTool();
    private final QueryLogsTool logsTool = new QueryLogsTool();
    private final ListAlertsTool alertsTool = new ListAlertsTool();
    private final QueryServiceStatusTool serviceStatusTool = new QueryServiceStatusTool();
    private final TraceRequestTool traceTool = new TraceRequestTool();
    private final ListServersTool serversTool = new ListServersTool();
    private final CorrelateEvidenceTool correlateTool = new CorrelateEvidenceTool();
    private final PlanRemediationTool remediationTool = new PlanRemediationTool();

    /**
     * 同一台机器的数值必须处处一致：这是多步诊断可信的前提
     */
    @Test
    void fixtures_areConsistentAcrossTools() {
        Map<String, Object> metrics = MetricFixtures.basic("server-003");
        Map<String, Object> trend = asMap(trendTool.execute(Map.of("serverId", "server-003")));

        Map<String, Object> summary = asMap(trend.get("summary"));
        assertEquals(88, metrics.get("mem"), "指标快照的内存值");
        assertEquals(88, summary.get("memPeak"), "趋势峰值必须与快照一致，否则关联分析会互相矛盾");
        assertEquals("持续恶化", summary.get("direction"));

        List<?> samples = (List<?>) trend.get("samples");
        assertEquals(10, samples.size(), "固定 10 个采样点，便于模型判断斜率");
    }

    /**
     * 趋势工具接受服务名：计划是一次性生成的，模型往往只知道服务名而不知道部署机器
     */
    @Test
    void trend_acceptsServiceNameAndMapsToServer() {
        Map<String, Object> trend = asMap(trendTool.execute(Map.of("serverId", "mysql-primary")));

        assertEquals("server-003", trend.get("serverId"), "服务名要能落到部署机器");
        assertEquals(60, trend.get("windowMinutes"), "未指定窗口时用默认 60 分钟");

        Map<String, Object> summary = asMap(trend.get("summary"));
        List<?> breaches = (List<?>) summary.get("breaches");
        assertFalse(breaches.isEmpty(), "该机器处于异常，必须给出越线项");
    }

    /**
     * 日志的 target 同时接受 serverId 与服务名，两种叫法要落到同一批日志
     */
    @Test
    void logs_normalizeTargetAliases() {
        Map<String, Object> byServer = asMap(logsTool.execute(Map.of("target", "server-003")));
        Map<String, Object> byService = asMap(logsTool.execute(Map.of("target", "mysql-primary")));

        assertEquals(byService.get("target"), byServer.get("target"));
        assertEquals(byService.get("count"), byServer.get("count"));
        assertTrue((Integer) byServer.get("count") > 0);
    }

    /**
     * 未知 target 不编造日志：返回空集 + 说明，让模型据此判断"没有证据"
     */
    @Test
    void logs_unknownTarget_returnsEmptyWithNote() {
        Map<String, Object> result = asMap(logsTool.execute(Map.of("target", "server-999")));

        assertEquals(0, result.get("count"));
        assertTrue(result.containsKey("note"), "空结果必须解释原因，否则模型会以为工具坏了");
    }

    /**
     * 缺 target 时不默认到某台机器：错查到无关机器会直接污染根因判断
     */
    @Test
    void logs_blankTarget_doesNotSilentlyDefault() {
        Map<String, Object> result = asMap(logsTool.execute(Map.of()));

        assertEquals(0, result.get("count"));
        assertFalse(result.containsKey("target"), "不应凭空返回一个目标");
    }

    @Test
    void alerts_filterBySeverityAndStatus() {
        Map<String, Object> firing = asMap(alertsTool.execute(Map.of("status", "firing")));
        assertEquals(3, firing.get("count"));

        Map<String, Object> p1 = asMap(alertsTool.execute(Map.of("severity", "P1")));
        List<?> alerts = (List<?>) p1.get("alerts");
        assertEquals(1, alerts.size());
        assertEquals("order-service", asMap(alerts.get(0)).get("target"));
    }

    @Test
    void servers_filterByRole() {
        Map<String, Object> db = asMap(serversTool.execute(Map.of("role", "db")));

        assertEquals(1, db.get("count"));
        assertEquals("server-003", asMap(((List<?>) db.get("servers")).get(0)).get("serverId"));
    }

    /**
     * 证据充分时必须给出排序后的根因：索引缺失为主因，其余为放大因素
     */
    @Test
    void correlate_identifiesPrimaryCauseAndKeepsAmplifiers() {
        Map<String, Object> result = asMap(correlateTool.execute(Map.of(
                "traces", traceTool.execute(Map.of("service", "order-service")),
                "logs", logsTool.execute(Map.of("target", "order-service", "level", "ERROR")),
                "dependencyLogs", logsTool.execute(Map.of("target", "mysql-primary")),
                "trend", trendTool.execute(Map.of("serverId", "mysql-primary")),
                "serviceStatus", serviceStatusTool.execute(Map.of("service", "order-service")))));

        assertEquals("ROOT_CAUSE_IDENTIFIED", result.get("verdict"));
        List<?> causes = (List<?>) result.get("rootCauses");
        assertTrue(causes.size() >= 2, "主因之外还应列出放大因素");

        Map<String, Object> primary = asMap(causes.get(0));
        assertEquals("MISSING_INDEX", primary.get("causeId"));
        assertEquals("PRIMARY", primary.get("role"));
        assertTrue((Double) primary.get("confidence") >= 0.8, "证据齐全时主因置信度应足够高");

        Map<String, Object> secondary = asMap(causes.get(1));
        assertEquals("AMPLIFIER", secondary.get("role"), "非首位候选必须标成放大因素，否则作答会把它们并列");
    }

    /**
     * 干扰项必须被显式排除，而不是沉默消失
     */
    @Test
    void correlate_rulesOutUnrelatedCpuAlert() {
        Map<String, Object> result = asMap(correlateTool.execute(Map.of(
                "traces", traceTool.execute(Map.of("service", "order-service")),
                "logs", logsTool.execute(Map.of("target", "portal-web")),
                "alerts", alertsTool.execute(Map.of("status", "firing")))));

        List<?> ruledOut = (List<?>) result.get("ruledOut");
        assertTrue(ruledOut.stream()
                        .map(this::asMap)
                        .anyMatch(item -> String.valueOf(item.get("target")).contains("server-001")),
                "server-001 的 CPU 告警来自批处理任务，应被明确排除并给出理由");
    }

    @Test
    void correlate_withoutEvidence_refusesToGuess() {
        Map<String, Object> result = asMap(correlateTool.execute(Map.of()));

        assertEquals("INSUFFICIENT_EVIDENCE", result.get("verdict"));
        assertTrue(((List<?>) result.get("rootCauses")).isEmpty());
    }

    /**
     * 只有告警时不足以定位根因：告警说"哪里不对"，说不出"为什么"
     */
    @Test
    void correlate_alertsOnly_needsMoreEvidence() {
        Map<String, Object> result = asMap(correlateTool.execute(Map.of(
                "alerts", alertsTool.execute(Map.of("status", "firing")))));

        assertEquals("NEED_MORE_EVIDENCE", result.get("verdict"));
        List<?> missing = (List<?>) result.get("missingEvidence");
        assertTrue(missing.contains("traces") && missing.contains("logs"),
                "要指出还缺什么证据，模型才知道下一步该补哪一类");
    }

    /**
     * 证据参数类型不符必须拒收：把指标 Map 传给 traces 会被误读成"链路没有数据"
     */
    @Test
    void correlate_rejectsMismatchedEvidenceType() {
        Map<String, Object> metrics = MetricFixtures.basic("server-001");
        Map<String, Object> result = asMap(correlateTool.execute(Map.of(
                "traces", metrics,
                "serviceStatus", metrics)));

        assertEquals("INSUFFICIENT_EVIDENCE", result.get("verdict"));
        List<?> ignored = (List<?>) result.get("ignoredInputs");
        assertTrue(ignored.contains("traces") && ignored.contains("serviceStatus"),
                "类型不符的参数要列出来，否则模型不知道自己传错了");
        assertTrue(String.valueOf(result.get("note")).contains("类型不匹配"));
    }

    /**
     * 处置方案必须可直接照做：带风险、审批、回滚、验证，且永不声称已执行
     */
    @Test
    void remediation_planIsSafeAndActionable() {
        Map<String, Object> correlation = asMap(correlateTool.execute(Map.of(
                "traces", traceTool.execute(Map.of("service", "order-service")),
                "logs", logsTool.execute(Map.of("target", "order-service")),
                "dependencyLogs", logsTool.execute(Map.of("target", "mysql-primary")))));

        Map<String, Object> plan = asMap(remediationTool.execute(Map.of("rootCause", correlation)));

        assertEquals(Boolean.TRUE, plan.get("dryRun"), "工具不得声称已执行变更");
        assertEquals(Boolean.TRUE, plan.get("requiresApproval"));
        assertEquals("order-service", plan.get("service"));

        List<?> steps = (List<?>) plan.get("steps");
        assertTrue(steps.size() >= 3);
        for (Object raw : steps) {
            Map<String, Object> step = asMap(raw);
            for (String field : List.of("phase", "action", "risk", "rollback", "verify")) {
                assertNotNull(step.get(field), "处置步骤缺少 " + field + "，值班同学无法照着执行");
            }
        }
        Map<String, Object> basedOn = asMap(plan.get("basedOn"));
        assertEquals("MISSING_INDEX", basedOn.get("causeId"), "方案必须引用根因，不能凭空生成");
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> asMap(Object value) {
        return (Map<String, Object>) value;
    }
}
