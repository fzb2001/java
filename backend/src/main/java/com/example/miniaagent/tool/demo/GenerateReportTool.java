package com.example.miniaagent.tool.demo;

import com.example.miniaagent.tool.Tool;
import com.example.miniaagent.tool.model.ToolMetadata;
import lombok.extern.slf4j.Slf4j;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 生成分析报告 Tool
 * <p>
 * 能力单元：GENERATE_REPORT（属于 "metric-analysis" 能力域）
 * <p>
 * V1 示例 Tool：读取指标与分析结论，拼装成可读的文本报告，作为整条执行链路的最终输出。
 * <p>
 * 输入：metrics（可选）、analysis（可选）
 * 输出：String 类型的多行报告
 * <p>
 * 符合 AP-015: Tool 负责提供具体能力
 * 符合 AP-033: Action 与 Tool 分离
 */
@Slf4j
public class GenerateReportTool implements Tool {

    @Override
    public String getAction() {
        return "GENERATE_REPORT";
    }

    @Override
    public ToolMetadata getMetadata() {
        return ToolMetadata.builder()
                .toolId("generate-report")
                .name("生成分析报告")
                .type("REPORT_GENERATE")
                .description("根据服务器指标与分析结论生成文本报告")
                .whenToUse("用户明确要「报告 / 书面材料 / 完整结论 / 出一份」")
                .whenNotToUse("只是随口问一句；生成报告不能替代分析，没做分析时不应直接出报告")
                .inputSchema(Map.of(
                        "metrics", "Object，服务器指标（QUERY_METRIC 或 QUERY_METRIC_DEEP 的输出）",
                        "analysis", "Object，分析结果（ANALYZE_METRIC 的输出）"))
                .outputSchema(Map.of(
                        "report", "String，多行文本报告"))
                .permission("REPORT_GENERATE")
                .build();
    }

    @Override
    @SuppressWarnings("unchecked")
    public Object execute(Map<String, Object> input) {
        Map<String, Object> metrics = new LinkedHashMap<>();
        if (input != null && input.get("metrics") instanceof Map) {
            metrics.putAll((Map<String, Object>) input.get("metrics"));
        }
        Map<String, Object> analysis = new LinkedHashMap<>();
        if (input != null && input.get("analysis") instanceof Map) {
            analysis.putAll((Map<String, Object>) input.get("analysis"));
        }
        log.info("GenerateReportTool executing: serverId={}", metrics.get("serverId"));

        StringBuilder report = new StringBuilder();
        report.append("========== 服务器指标分析报告 ==========\n");
        report.append("生成时间: ").append(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))).append("\n");
        report.append("服务器:   ").append(metrics.getOrDefault("serverId", "unknown")).append("\n");
        report.append("主机名:   ").append(metrics.getOrDefault("hostname", "unknown")).append("\n");
        report.append("----------------------------------------\n");
        report.append("CPU 使用率: ").append(metrics.getOrDefault("cpu", "-")).append("%\n");
        report.append("内存使用率: ").append(metrics.getOrDefault("mem", "-")).append("%\n");
        report.append("磁盘使用率: ").append(metrics.getOrDefault("disk", "-")).append("%\n");
        report.append("----------------------------------------\n");
        report.append("健康状态: ").append(analysis.getOrDefault("level", "UNKNOWN")).append("\n");
        report.append("分析摘要: ").append(analysis.getOrDefault("summary", "-")).append("\n");

        Object issuesObj = analysis.get("issues");
        if (issuesObj instanceof List && !((List<?>) issuesObj).isEmpty()) {
            report.append("异常明细:\n");
            int index = 1;
            for (Object issue : (List<?>) issuesObj) {
                report.append("  ").append(index++).append(". ").append(issue).append("\n");
            }
        }

        report.append("========================================");
        return report.toString();
    }
}
