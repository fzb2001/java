package com.example.miniaagent.tool.demo;

import com.example.miniaagent.tool.Tool;
import com.example.miniaagent.tool.model.ToolMetadata;
import lombok.extern.slf4j.Slf4j;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 查询服务链路统计 Tool
 * <p>
 * 能力单元：TRACE_REQUEST（属于 "observability" 能力域）
 * <p>
 * 把视角从"机器"切到"请求"：spanBreakdown 直接回答"这 1240ms 花在哪一段"。
 * 这是排查里最容易被跳过、却最省时间的一步——没有它，模型只能拿 CPU 高低猜瓶颈，
 * 而瓶颈完全可能在这台机器之外的 DB 上。
 * <p>
 * 符合 AP-015: Tool 负责提供具体能力
 * 符合 AP-033: Action 与 Tool 分离
 */
@Slf4j
public class TraceRequestTool implements Tool {

    @Override
    public String getAction() {
        return "TRACE_REQUEST";
    }

    @Override
    public ToolMetadata getMetadata() {
        return ToolMetadata.builder()
                .toolId("trace-request")
                .name("查询服务链路统计")
                .type("TRACE_READ")
                .description("查询服务的请求量、P95/P99、错误率、慢接口与 span 耗时占比")
                .whenToUse("服务变慢或报错，需要定位耗时集中在应用代码、数据库、缓存还是网络")
                .whenNotToUse("要看具体异常文本（用 QUERY_LOGS）；或只要机器维度的资源占用")
                .inputSchema(Map.of(
                        "service", "String，服务名，如 order-service"))
                .outputSchema(Map.of(
                        "service", "String，服务名",
                        "requestCount", "long，时间窗内请求数",
                        "p99Ms", "long，P99 延迟",
                        "p95Ms", "long，P95 延迟",
                        "avgMs", "long，平均延迟",
                        "errorRate", "double，错误率",
                        "spanBreakdown", "Object，各 span 耗时占比（%）",
                        "slowestEndpoints", "List<Object>，最慢接口",
                        "topErrors", "List<Object>，高频异常"))
                .permission("TRACE_READ")
                .build();
    }

    @Override
    public Object execute(Map<String, Object> input) {
        Object raw = input == null ? null : input.get("service");
        if (raw == null || String.valueOf(raw).isBlank()) {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("error", "缺少 service 参数，无法确定要查哪个服务的链路");
            return result;
        }
        String service = String.valueOf(raw).trim();
        log.info("TraceRequestTool executing: service={}", service);
        return OpsFixtures.traces(service);
    }
}
