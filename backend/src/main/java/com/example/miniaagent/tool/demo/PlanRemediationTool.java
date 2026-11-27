package com.example.miniaagent.tool.demo;

import com.example.miniaagent.tool.Tool;
import com.example.miniaagent.tool.model.ToolMetadata;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 生成处置方案 Tool
 * <p>
 * 能力单元：PLAN_REMEDIATION（属于 "ops-diagnosis" 能力域）
 * <p>
 * 输出的是<b>待审批的处置步骤</b>，不是已经执行的变更：每步都带风险等级、是否需要审批、
 * 回滚动作与验证口径，且命令统一标记为 dry-run。
 * <p>
 * 为什么单独成一步而不是让作答模型顺手写建议：处置方案要能被 DBA/值班同学照着执行，
 * 它的结构（风险、回滚、验证）必须稳定；自由文本在这些字段上一定会漏。
 * <p>
 * 符合 AP-015: Tool 负责提供具体能力
 * 符合 AP-033: Action 与 Tool 分离
 */
@Slf4j
public class PlanRemediationTool implements Tool {

    @Override
    public String getAction() {
        return "PLAN_REMEDIATION";
    }

    @Override
    public ToolMetadata getMetadata() {
        return ToolMetadata.builder()
                .toolId("plan-remediation")
                .name("生成处置方案")
                .type("OPS_PLAN")
                .description("根据根因生成分阶段处置步骤，含风险等级、审批要求、回滚与验证方式")
                .whenToUse("已定位根因，用户要「怎么处理 / 给方案 / 先做什么」")
                .whenNotToUse("根因还没定位（先做 CORRELATE_EVIDENCE）；用户只想要一份分析报告（用 GENERATE_REPORT）")
                .inputSchema(Map.of(
                        "rootCause", "Object，CORRELATE_EVIDENCE 的输出",
                        "serviceStatus", "Object，QUERY_SERVICE_STATUS 的输出（可选，用于确定服务名）",
                        "service", "String，服务名（可选，默认 order-service）"))
                .outputSchema(Map.of(
                        "planId", "String，方案编号",
                        "service", "String，目标服务",
                        "basedOn", "Object，引用的根因与置信度",
                        "steps", "List<Object>，每项含 order/phase/action/risk/requiresApproval/rollback/verify",
                        "estimatedMinutes", "int，预计耗时",
                        "dryRun", "boolean，恒为 true（本工具不执行任何变更）",
                        "requiresApproval", "boolean，是否需要人工审批"))
                .permission("OPS_PLAN")
                .build();
    }

    @Override
    public Object execute(Map<String, Object> input) {
        Map<String, Object> safe = input == null ? Map.of() : input;
        Map<String, Object> rootCause = firstCause(safe.get("rootCause"));
        String causeId = rootCause.get("causeId") == null ? "UNKNOWN" : String.valueOf(rootCause.get("causeId"));
        String service = resolveService(safe, rootCause);

        List<Map<String, Object>> steps = new ArrayList<>();
        int estimatedMinutes;
        switch (causeId) {
            case "MISSING_INDEX" -> {
                steps.add(step(1, "立即", "对 GET /api/orders 入口限流至 200 QPS，并开启 60s 本地缓存兜底",
                        "LOW", false,
                        "关闭限流开关与本地缓存",
                        "入口 P99 回落到 500ms 以内，错误率低于 1%",
                        "dry-run: kubectl patch ingress order-service --rate-limit=200rps"));
                steps.add(step(2, "立即", "确认慢查询语句与执行计划，告知交易组暂停该查询的新流量",
                        "LOW", false,
                        "无需回滚（只读操作）",
                        "EXPLAIN 显示 type=ALL、rows≈1.24M",
                        "dry-run: mysql -e \"EXPLAIN SELECT * FROM orders WHERE user_id=? AND status IN (...)\""));
                steps.add(step(3, "短期", "在线添加复合索引 idx_orders_user_status_created(user_id, status, created_at)",
                        "MEDIUM", true,
                        "DROP INDEX idx_orders_user_status_created ON orders",
                        "rows_examined 从 124 万降到千级，查询耗时低于 50ms",
                        "dry-run: ALTER TABLE orders ADD INDEX idx_orders_user_status_created (user_id, status, created_at), ALGORITHM=INPLACE"));
                steps.add(step(4, "短期", "连接池 maximumPoolSize 由 20 调至 40，并设置获取连接超时 1s",
                        "MEDIUM", true,
                        "恢复为 20 并重启应用",
                        "HikariPool 等待告警消失，活跃连接稳定在 40 以下",
                        "dry-run: 更新 order-service configmap: hikari.maximum-pool-size=40"));
                steps.add(step(5, "复盘", "为 orders 表建立慢查询巡检，并把 SQL 评审加入上线清单",
                        "LOW", false,
                        "无需回滚",
                        "连续 7 天无 rows_examined 超过 10 万的查询",
                        "dry-run: 提交巡检规则 PR"));
                estimatedMinutes = 45;
            }
            case "BUFFER_POOL_PRESSURE" -> {
                steps.add(step(1, "立即", "先处理慢 SQL 降低物理读，避免用扩容掩盖问题",
                        "LOW", false, "无需回滚",
                        "buffer pool 命中率回到 99% 以上",
                        "dry-run: 观察 SHOW GLOBAL STATUS LIKE 'Innodb_buffer_pool_read%'"));
                steps.add(step(2, "短期", "评估实例规格：当前内存 88%，buffer pool 偏小",
                        "MEDIUM", true, "缩容需再次审批",
                        "内存稳定低于 80% 且命中率高于 99%",
                        "dry-run: 申请 db 规格 8C32G -> 8C64G"));
                steps.add(step(3, "复盘", "补充内存水位告警的容量规划基线", "LOW", false, "无需回滚",
                        "月度容量报告包含 buffer pool 命中率", "dry-run: 更新容量看板"));
                estimatedMinutes = 90;
            }
            case "POOL_EXHAUSTED" -> {
                steps.add(step(1, "立即", "将连接获取超时从 2s 降到 800ms，快速失败避免线程堆积",
                        "LOW", false, "恢复为 2s",
                        "线程数不再打满，5xx 由超时变为明确的降级响应",
                        "dry-run: 更新 configmap: hikari.connection-timeout=800"));
                steps.add(step(2, "短期", "排查长事务与未关闭连接，确认无连接泄漏",
                        "MEDIUM", true, "无需回滚（只读排查）",
                        "连接平均持有时间低于 50ms",
                        "dry-run: mysql -e \"SELECT * FROM information_schema.innodb_trx\""));
                estimatedMinutes = 60;
            }
            default -> {
                steps.add(step(1, "立即", "补齐证据后再决定处置：先取链路统计与错误日志",
                        "LOW", false, "无需回滚", "能指出耗时集中在哪一段",
                        "dry-run: TRACE_REQUEST / QUERY_LOGS"));
                estimatedMinutes = 15;
            }
        }

        boolean requiresApproval = steps.stream().anyMatch(s -> Boolean.TRUE.equals(s.get("requiresApproval")));

        Map<String, Object> basedOn = new LinkedHashMap<>();
        basedOn.put("causeId", causeId);
        basedOn.put("confidence", rootCause.get("confidence"));
        basedOn.put("title", rootCause.get("title"));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("planId", "RMD-" + System.currentTimeMillis());
        result.put("service", service);
        result.put("basedOn", basedOn);
        result.put("steps", steps);
        result.put("estimatedMinutes", estimatedMinutes);
        result.put("dryRun", true);
        result.put("requiresApproval", requiresApproval);
        log.info("PlanRemediationTool: service={}, cause={}, steps={}", service, causeId, steps.size());
        return result;
    }

    /**
     * 兼容两种入参形态：单个根因对象，或 CORRELATE_EVIDENCE 的整体输出（取排序第一的候选）
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> firstCause(Object rootCause) {
        if (!(rootCause instanceof Map<?, ?> map)) {
            return Map.of();
        }
        Object list = map.get("rootCauses");
        if (list instanceof List<?> causes && !causes.isEmpty() && causes.get(0) instanceof Map<?, ?> first) {
            return (Map<String, Object>) first;
        }
        return (Map<String, Object>) map;
    }

    @SuppressWarnings("unchecked")
    private String resolveService(Map<String, Object> input, Map<String, Object> rootCause) {
        Object service = input.get("service");
        if (service != null && !String.valueOf(service).isBlank()) {
            return String.valueOf(service).trim();
        }
        Object status = input.get("serviceStatus");
        if (status instanceof Map<?, ?> map && map.get("service") != null) {
            return String.valueOf(map.get("service"));
        }
        Object fromCause = rootCause.get("service");
        return fromCause == null ? "order-service" : String.valueOf(fromCause);
    }

    private Map<String, Object> step(int order, String phase, String action, String risk,
                                     boolean requiresApproval, String rollback, String verify,
                                     String command) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("order", order);
        map.put("phase", phase);
        map.put("action", action);
        map.put("risk", risk);
        map.put("requiresApproval", requiresApproval);
        map.put("rollback", rollback);
        map.put("verify", verify);
        map.put("command", command);
        return map;
    }
}
