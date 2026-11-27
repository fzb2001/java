package com.example.miniaagent.tool.demo;

import com.example.miniaagent.tool.Tool;
import com.example.miniaagent.tool.model.ToolMetadata;
import lombok.extern.slf4j.Slf4j;

import java.util.Map;

/**
 * 查询活跃告警 Tool
 * <p>
 * 能力单元：LIST_ALERTS（属于 "observability" 能力域）
 * <p>
 * 告警是"已经被人定义过的问题"，能快速给出严重级别与开始时间；
 * 但它也可能是噪音（批处理任务把 CPU 打满），所以输出保留 rule 与 target，
 * 让后续关联分析能判断哪些告警和主诉无关。
 * <p>
 * 符合 AP-015: Tool 负责提供具体能力
 * 符合 AP-033: Action 与 Tool 分离
 */
@Slf4j
public class ListAlertsTool implements Tool {

    @Override
    public String getAction() {
        return "LIST_ALERTS";
    }

    @Override
    public ToolMetadata getMetadata() {
        return ToolMetadata.builder()
                .toolId("list-alerts")
                .name("查询活跃告警")
                .type("ALERT_READ")
                .description("列出当前告警及其级别、目标、持续时长与触发规则")
                .whenToUse("要确认故障的影响范围与官方定级；或想快速知道系统认为哪里有问题")
                .whenNotToUse("告警已明确指向机器，且要的是具体原因（用 QUERY_LOGS / CORRELATE_EVIDENCE）")
                .inputSchema(Map.of(
                        "status", "String，告警状态 firing/resolved（可选，默认全部）",
                        "severity", "String，级别过滤 P1/P2/P3（可选）"))
                .outputSchema(Map.of(
                        "count", "int，告警数",
                        "firingCount", "long，未恢复数量",
                        "alerts", "List<Object>，每项含 alertId/severity/status/target/title/startedAt/durationMinutes/rule"))
                .permission("ALERT_READ")
                .build();
    }

    @Override
    public Object execute(Map<String, Object> input) {
        String status = input == null ? null : asText(input.get("status"));
        String severity = input == null ? null : asText(input.get("severity"));
        log.info("ListAlertsTool executing: status={}, severity={}", status, severity);
        return OpsFixtures.alerts(status, severity);
    }

    private String asText(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}
