package com.example.miniaagent.tool.demo;

import com.example.miniaagent.tool.Tool;
import com.example.miniaagent.tool.model.ToolMetadata;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 分析服务器指标 Tool
 * <p>
 * 能力单元：ANALYZE_METRIC（属于 "metric-analysis" 能力域）
 * <p>
 * V1 示例 Tool：读取 QueryMetricTool 产出的指标，按阈值判断服务器是否异常并给出原因列表。
 * <p>
 * 输入：metrics（必填，QueryMetricTool 输出的指标 Map）
 * 输出：Map 包含 level（NORMAL / WARNING / CRITICAL）、issues（异常原因列表）、summary
 * <p>
 * 符合 AP-015: Tool 负责提供具体能力
 * 符合 AP-033: Action 与 Tool 分离
 */
@Slf4j
public class AnalyzeMetricTool implements Tool {

    /**
     * CPU 告警阈值（%）
     */
    private static final int CPU_WARN = 80;

    /**
     * CPU 严重阈值（%）
     */
    private static final int CPU_CRITICAL = 90;

    /**
     * 内存告警阈值（%）
     */
    private static final int MEM_WARN = 85;

    @Override
    public String getAction() {
        return "ANALYZE_METRIC";
    }

    @Override
    public ToolMetadata getMetadata() {
        return ToolMetadata.builder()
                .toolId("analyze-metric")
                .name("分析服务器指标")
                .type("METRIC_ANALYZE")
                .description("根据服务器指标判断是否异常并生成原因列表")
                .whenToUse("用户要「有没有问题 / 什么原因 / 严不严重」，且本次已经有查询步骤")
                .whenNotToUse("只要数字；或本次没有查询步骤（没有数据可分析）")
                .inputSchema(Map.of(
                        "metrics", "Object，服务器指标（QUERY_METRIC 或 QUERY_METRIC_DEEP 的输出）"))
                .outputSchema(Map.of(
                        "level", "String，健康级别 NORMAL/WARNING/CRITICAL",
                        "issues", "List<String>，异常原因列表",
                        "summary", "String，分析摘要",
                        "serverId", "String，服务器ID"))
                .permission("DEVICE_READ")
                .build();
    }

    @Override
    @SuppressWarnings("unchecked")
    public Object execute(Map<String, Object> input) {
        Map<String, Object> metrics = new LinkedHashMap<>();
        if (input != null && input.get("metrics") instanceof Map) {
            metrics.putAll((Map<String, Object>) input.get("metrics"));
        }
        log.info("AnalyzeMetricTool executing: metrics={}", metrics);

        List<String> issues = new ArrayList<>();
        int level = 0; // 0=NORMAL 1=WARNING 2=CRITICAL

        int cpu = toInt(metrics.get("cpu"));
        int mem = toInt(metrics.get("mem"));
        int disk = toInt(metrics.get("disk"));

        if (cpu >= CPU_CRITICAL) {
            level = Math.max(level, 2);
            issues.add("CPU 使用率 " + cpu + "% 超过严重阈值 " + CPU_CRITICAL + "%");
        } else if (cpu >= CPU_WARN) {
            level = Math.max(level, 1);
            issues.add("CPU 使用率 " + cpu + "% 超过告警阈值 " + CPU_WARN + "%");
        }

        if (mem >= MEM_WARN) {
            level = Math.max(level, 1);
            issues.add("内存使用率 " + mem + "% 超过告警阈值 " + MEM_WARN + "%");
        }

        String levelName = level >= 2 ? "CRITICAL" : (level == 1 ? "WARNING" : "NORMAL");
        String summary = issues.isEmpty()
                ? "服务器各项指标正常"
                : "检测到 " + issues.size() + " 项异常";

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("level", levelName);
        result.put("issues", issues);
        result.put("summary", summary);
        result.put("serverId", metrics.get("serverId"));

        return result;
    }

    private int toInt(Object value) {
        if (value == null) {
            return 0;
        }
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
