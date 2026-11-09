package com.example.miniaagent.tool.demo;

import com.example.miniaagent.tool.Tool;
import com.example.miniaagent.tool.model.ToolMetadata;
import lombok.extern.slf4j.Slf4j;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 查询服务器全量指标 Tool（深度版）
 * <p>
 * 能力单元同样是 QUERY_METRIC，与 {@link QueryMetricTool}（基础版）构成同一 action 下的两个实现，
 * 这是 LLM Tool 选择器的真实决策空间。
 * <p>
 * 与基础版的差异仅在输出覆盖范围：额外返回系统负载、网络流量、进程数与近期采样，
 * 输入契约保持一致（serverId 可选），因此 Planner 无需感知最终选择了哪个 Tool。
 * <p>
 * 符合 AP-015: Tool 负责提供具体能力
 * 符合 AP-033: Action 与 Tool 分离
 */
@Slf4j
public class QueryMetricDeepTool implements Tool {

    @Override
    public String getAction() {
        return "QUERY_METRIC";
    }

    @Override
    public ToolMetadata getMetadata() {
        Map<String, Object> outputSchema = new LinkedHashMap<>();
        outputSchema.put("serverId", "String，服务器ID");
        outputSchema.put("hostname", "String，主机名");
        outputSchema.put("cpu", "int，CPU使用率%");
        outputSchema.put("mem", "int，内存使用率%");
        outputSchema.put("disk", "int，磁盘使用率%");
        outputSchema.put("load1", "double，1分钟平均负载");
        outputSchema.put("load5", "double，5分钟平均负载");
        outputSchema.put("networkIn", "int，入站流量（Mbps）");
        outputSchema.put("networkOut", "int，出站流量（Mbps）");
        outputSchema.put("processCount", "int，进程数");
        outputSchema.put("recentSamples", "List<Integer>，近期 CPU 采样");
        outputSchema.put("status", "String，健康状态 NORMAL/WARNING/CRITICAL");

        return ToolMetadata.builder()
                .toolId("query-metric-deep")
                .name("查询服务器全量指标")
                .type("METRIC_QUERY")
                .description("查询 CPU、内存、磁盘、系统负载、网络流量、进程数与近期采样，适合全面体检")
                .inputSchema(Map.of(
                        "serverId", "String，服务器ID（可选，默认 " + MetricFixtures.DEFAULT_SERVER_ID + "）"))
                .outputSchema(outputSchema)
                .permission("DEVICE_READ")
                .build();
    }

    @Override
    public Object execute(Map<String, Object> input) {
        String serverId = input != null && input.get("serverId") != null
                ? String.valueOf(input.get("serverId"))
                : MetricFixtures.DEFAULT_SERVER_ID;
        log.info("QueryMetricDeepTool executing: serverId={}", serverId);
        return MetricFixtures.deep(serverId);
    }
}
