package com.example.miniaagent.tool.demo;

import com.example.miniaagent.tool.Tool;
import com.example.miniaagent.tool.model.ToolMetadata;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 证据关联 Tool
 * <p>
 * 能力单元：CORRELATE_EVIDENCE（属于 "ops-diagnosis" 能力域）
 * <p>
 * 与 {@link AnalyzeMetricTool} 的边界：那个只看一份指标做阈值判断，回答"这台机器有没有异常"；
 * 这个要同时看指标、趋势、日志、链路、告警，回答"几个现象是不是同一件事、主因是什么"。
 * <p>
 * <b>为什么不直接把证据丢给作答模型总结</b>：多源证据的相关性判断需要"哪些证据支持同一假设、
 * 哪些只是噪音"，让作答模型在生成阶段临时完成这件事，会出现"哪个证据排在前面就信哪个"。
 * 关联单独成步，结论才可以被复核、被写进轨迹、被处置方案引用。
 * <p>
 * 所有入参都可选，但至少要有两类证据；证据不足时返回 NEED_MORE_EVIDENCE 而不是硬给结论。
 * <p>
 * 符合 AP-015: Tool 负责提供具体能力
 * 符合 AP-033: Action 与 Tool 分离
 */
@Slf4j
public class CorrelateEvidenceTool implements Tool {

    @Override
    public String getAction() {
        return "CORRELATE_EVIDENCE";
    }

    @Override
    public ToolMetadata getMetadata() {
        return ToolMetadata.builder()
                .toolId("correlate-evidence")
                .name("多源证据关联")
                .type("OPS_DIAGNOSE")
                .description("把指标、趋势、日志、链路、告警交叉比对，输出按可能性排序的根因候选与排除项")
                .whenToUse("已经收集到两类以上证据（如链路 + 日志），需要判断主因、区分主因与放大因素、排除无关告警")
                .whenNotToUse("只有一份指标（用 ANALYZE_METRIC 即可）；或还没收集任何证据")
                .inputSchema(Map.of(
                        "traces", "Object，TRACE_REQUEST 的输出",
                        "logs", "Object，QUERY_LOGS 查应用/服务侧的输出",
                        "dependencyLogs", "Object，QUERY_LOGS 查依赖方（如下游数据库）的输出",
                        "alerts", "Object，LIST_ALERTS 的输出",
                        "metrics", "Object，QUERY_METRIC 或 QUERY_METRIC_DEEP 的输出",
                        "trend", "Object，QUERY_METRIC_TREND 的输出",
                        "serviceStatus", "Object，QUERY_SERVICE_STATUS 的输出"))
                .outputSchema(Map.of(
                        "verdict", "String，ROOT_CAUSE_IDENTIFIED / NEED_MORE_EVIDENCE / INSUFFICIENT_EVIDENCE",
                        "rootCauses", "List<Object>，每项含 causeId/rank/title/role/confidence/evidence/suggestion",
                        "ruledOut", "List<Object>，被排除的干扰项及理由",
                        "evidenceUsed", "List<String>，实际参与判断的证据类型",
                        "ignoredInputs", "List<String>，类型不匹配被拒收的参数",
                        "missingEvidence", "List<String>，建议补充的证据类型"))
                .permission("OPS_DIAGNOSE")
                .build();
    }

    @Override
    public Object execute(Map<String, Object> input) {
        Map<String, Object> safe = input == null ? Map.of() : input;

        Object traces = safe.get("traces");
        Object logs = safe.get("logs");
        Object dependencyLogs = safe.get("dependencyLogs");
        Object alerts = safe.get("alerts");
        Object metrics = safe.get("metrics");
        Object trend = safe.get("trend");
        Object serviceStatus = safe.get("serviceStatus");

        List<String> used = new ArrayList<>();
        List<String> ignored = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        Map<String, Object> evidenceInput = new LinkedHashMap<>();
        evidenceInput.put("traces", orEmpty(traces));
        evidenceInput.put("logs", orEmpty(logs));
        evidenceInput.put("dependencyLogs", orEmpty(dependencyLogs));
        evidenceInput.put("alerts", orEmpty(alerts));
        evidenceInput.put("metrics", orEmpty(metrics));
        evidenceInput.put("trend", orEmpty(trend));
        evidenceInput.put("serviceStatus", orEmpty(serviceStatus));
        for (Map.Entry<String, Object> entry : evidenceInput.entrySet()) {
            if (entry.getValue() == null) {
                continue;
            }
            // 参数名与内容必须对得上：模型偶尔会把指标 Map 塞进 traces，静默接受会得出"没有 span 数据"，
            // 从而把"证据传错了"误判成"链路没问题"
            if (!accepts(entry.getKey(), entry.getValue())) {
                ignored.add(entry.getKey());
                continue;
            }
            used.add(entry.getKey());
            flatten(entry.getValue(), text);
        }

        List<String> missing = new ArrayList<>();
        for (String key : List.of("serviceStatus", "traces", "logs", "trend")) {
            if (!used.contains(key)) {
                missing.add(key);
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("evidenceUsed", used);
        result.put("missingEvidence", missing);
        if (!ignored.isEmpty()) {
            result.put("ignoredInputs", ignored);
        }

        if (used.isEmpty()) {
            result.put("verdict", "INSUFFICIENT_EVIDENCE");
            result.put("rootCauses", List.of());
            result.put("ruledOut", List.of());
            result.put("note", ignored.isEmpty()
                    ? "没有任何证据输入，无法做关联分析"
                    : "传入的证据与参数类型不匹配（" + String.join("、", ignored) + "），已拒收");
            log.warn("CorrelateEvidenceTool: 无可用证据, ignored={}", ignored);
            return result;
        }

        String blob = text.toString();
        int dbShare = spanShare(traces, "db.query");
        int memPeak = memPeak(trend, metrics);

        boolean slowQueryLog = containsAny(blob, "rows_examined", "SlowQuery", "selectOrdersByUser");
        boolean bufferPoolLow = containsAny(blob, "Buffer pool hit rate", "swap in");
        boolean poolWaiting = containsAny(blob, "HikariPool", "Connection is not available",
                "threads_connected=196", "Aborted connection");
        boolean batchNoise = containsAny(blob, "batch-export", "ExportJob");

        List<Map<String, Object>> causes = new ArrayList<>();
        if (dbShare >= 60 || slowQueryLog) {
            double confidence = 0.32 + 0.11 * ((dbShare >= 60 ? 2 : 0)
                    + (slowQueryLog ? 2 : 0) + (traces != null ? 1 : 0));
            causes.add(cause("MISSING_INDEX", "orders 表缺少 (user_id, status, created_at) 复合索引，"
                            + "订单列表查询全表扫描",
                    confidence,
                    List.of(
                            evidence(dbShare >= 60, "链路 span 中 db.query 占 " + dbShare + "%"),
                            evidence(slowQueryLog, "慢查询日志 rows_examined=1240000、耗时 1.62s"),
                            evidence(traces != null, "GET /api/orders P99 1180ms，为最慢接口")),
                    "为 orders(user_id, status, created_at) 建复合索引，并在上线前做 SQL 评审"));
        }
        if (bufferPoolLow || memPeak >= 85) {
            double confidence = 0.22 + 0.10 * ((bufferPoolLow ? 2 : 0) + (memPeak >= 85 ? 2 : 0)
                    + (trend != null ? 1 : 0));
            causes.add(cause("BUFFER_POOL_PRESSURE", "DB 内存 88%、buffer pool 命中率降到 91.2%，放大磁盘读",
                    confidence,
                    List.of(
                            evidence(bufferPoolLow, "buffer pool 命中率 91.2%（基线 99.7%）"),
                            evidence(memPeak >= 85, "内存峰值 " + memPeak + "%，超过 85% 阈值"),
                            evidence(trend != null, "趋势显示内存在窗口内持续爬升，属恶化而非稳态")),
                    "评估 innodb_buffer_pool_size；先解决索引问题，避免用加内存掩盖慢 SQL"));
        }
        if (poolWaiting) {
            double confidence = 0.20 + 0.10 * ((poolWaiting ? 2 : 0) + (traces != null ? 1 : 0));
            causes.add(cause("POOL_EXHAUSTED", "应用侧连接池上限 20 被打满，等待放大端到端延迟",
                    confidence,
                    List.of(
                            evidence(poolWaiting, "HikariPool 等待 2000ms、active=20/max=20"),
                            evidence(traces != null, "错误率 8.4% 以 SQLTimeoutException 为主")),
                    "索引生效后先观察；仍有等待再调大 maximumPoolSize，并避免无界排队"));
        }

        causes.sort(Comparator.comparingDouble(
                (Map<String, Object> cause) -> (Double) cause.get("confidence")).reversed());
        for (int i = 0; i < causes.size(); i++) {
            Map<String, Object> cause = causes.get(i);
            cause.put("rank", i + 1);
            cause.put("role", i == 0 ? "PRIMARY" : "AMPLIFIER");
        }

        List<Map<String, Object>> ruledOut = new ArrayList<>();
        if (batchNoise) {
            ruledOut.add(ruledOut("server-001 / portal-web",
                    "CPU 95% 来自 batch-export 批处理任务日志，与订单链路无调用关系"));
        }
        if (containsAny(blob, "redis-cache") && containsAny(blob, "hit rate 98.9", "latency 3ms")) {
            ruledOut.add(ruledOut("redis-cache", "命中率 98.9%、P99 3ms，缓存层健康"));
        }

        boolean enough = used.size() >= 2 && (used.contains("traces") || used.contains("logs"));
        String verdict;
        if (causes.isEmpty()) {
            verdict = "NEED_MORE_EVIDENCE";
        } else if (!enough) {
            verdict = "NEED_MORE_EVIDENCE";
        } else {
            verdict = "ROOT_CAUSE_IDENTIFIED";
        }

        result.put("verdict", verdict);
        result.put("rootCauses", causes);
        result.put("ruledOut", ruledOut);
        if (!"ROOT_CAUSE_IDENTIFIED".equals(verdict)) {
            result.put("note", "当前证据不足以定位根因，建议先补齐：" + String.join("、", missing));
        }
        log.info("CorrelateEvidenceTool: verdict={}, causes={}", verdict, causes.size());
        return result;
    }

    private Object orEmpty(Object value) {
        if (value instanceof Map<?, ?> map && map.isEmpty()) {
            return null;
        }
        if (value instanceof List<?> list && list.isEmpty()) {
            return null;
        }
        return value;
    }

    /**
     * 证据类型校验：每个参数只接受对应 action 的输出形态
     * <p>
     * 只检查一个特征字段就够：这些输出结构固定，命中即同类；
     * 过严的校验（字段全等）会在工具扩字段时误伤。
     */
    private boolean accepts(String param, Object value) {
        if (!(value instanceof Map<?, ?> map)) {
            return false;
        }
        return switch (param) {
            case "traces" -> map.containsKey("spanBreakdown");
            case "logs", "dependencyLogs" -> map.containsKey("logs");
            case "alerts" -> map.containsKey("alerts");
            case "metrics" -> map.containsKey("cpu");
            case "trend" -> map.containsKey("samples");
            case "serviceStatus" -> map.containsKey("dependencies");
            default -> true;
        };
    }

    private Map<String, Object> cause(String causeId, String title, double confidence,
                                      List<Map<String, Object>> evidenceItems, String suggestion) {
        List<String> points = new ArrayList<>();
        for (Map<String, Object> item : evidenceItems) {
            if (Boolean.TRUE.equals(item.get("supported"))) {
                points.add(String.valueOf(item.get("point")));
            }
        }

        Map<String, Object> map = new LinkedHashMap<>();
        map.put("causeId", causeId);
        map.put("title", title);
        map.put("confidence", Math.round(confidence * 100) / 100.0);
        map.put("evidence", points);
        map.put("suggestion", suggestion);
        return map;
    }

    private Map<String, Object> evidence(boolean supported, String point) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("supported", supported);
        map.put("point", point);
        return map;
    }

    private Map<String, Object> ruledOut(String target, String reason) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("target", target);
        map.put("reason", reason);
        return map;
    }

    @SuppressWarnings("unchecked")
    private int spanShare(Object traces, String spanKey) {
        if (!(traces instanceof Map<?, ?> map)) {
            return 0;
        }
        Object breakdown = map.get("spanBreakdown");
        if (!(breakdown instanceof Map<?, ?> spans)) {
            return 0;
        }
        Object share = spans.get(spanKey);
        return share instanceof Number number ? number.intValue() : 0;
    }

    @SuppressWarnings("unchecked")
    private int memPeak(Object trend, Object metrics) {
        int mem = 0;
        if (trend instanceof Map<?, ?> map && map.get("summary") instanceof Map<?, ?> summary) {
            if (summary.get("memPeak") instanceof Number number) {
                mem = number.intValue();
            }
        }
        if (mem == 0 && metrics instanceof Map<?, ?> map && map.get("mem") instanceof Number number) {
            mem = number.intValue();
        }
        return mem;
    }

    private boolean containsAny(String text, String... needles) {
        for (String needle : needles) {
            if (text.contains(needle)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 把任意嵌套结构摊平成文本：关联判断只需要"出现过什么"，不需要保持结构
     */
    private void flatten(Object value, StringBuilder sb) {
        if (value == null) {
            return;
        }
        if (value instanceof Map<?, ?> map) {
            map.forEach((key, item) -> {
                sb.append(key).append(' ');
                flatten(item, sb);
            });
            return;
        }
        if (value instanceof Iterable<?> iterable) {
            iterable.forEach(item -> flatten(item, sb));
            return;
        }
        sb.append(value).append(' ');
    }
}
