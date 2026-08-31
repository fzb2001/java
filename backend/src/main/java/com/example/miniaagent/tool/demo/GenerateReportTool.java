package com.example.miniaagent.tool.demo;

import com.example.miniaagent.tool.Tool;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 生成分析报告 Tool
 * <p>
 * 能力标识：GENERATE_REPORT
 * <p>
 * V1 示例 Tool：读取指标与分析结论，拼装成可读的文本报告，作为整条执行链路的最终输出。
 * <p>
 * 输入：
 * - metrics（可选）：QueryMetricTool 输出的指标 Map
 * - analysis（可选）：AnalyzeMetricTool 输出的分析结果 Map
 * <p>
 * 输出：String 类型的多行报告
 * <p>
 * 符合 AP-015: Tool 负责提供具体能力
 * 符合 AP-033: Action 与 Tool 分离
 */
@Slf4j
@Component
public class GenerateReportTool implements Tool {

    @Override
    public String getAction() {
        return "GENERATE_REPORT";
    }

    @Override
    public String getDescription() {
        return "根据服务器指标与分析结论生成文本报告";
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
