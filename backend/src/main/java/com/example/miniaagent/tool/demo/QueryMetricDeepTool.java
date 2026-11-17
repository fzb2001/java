package com.example.miniaagent.tool.demo;

import com.example.miniaagent.tool.Tool;
import com.example.miniaagent.tool.model.ToolMetadata;
import lombok.extern.slf4j.Slf4j;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 查询服务器全量指标 Tool（深度版）
 * <p>
 * 能力单元：QUERY_METRIC_DEEP（属于 "metric-analysis" 能力域）
 * <p>
 * 与基础版 {@link QueryMetricTool} 的差异仅在输出覆盖范围：额外返回系统负载、网络流量、
 * 进程数与近期采样。
 * <p>
 * <b>为什么它是独立 action 而不是 QUERY_METRIC 的第二个实现</b>：
 * 曾经两者共用 QUERY_METRIC，{@code ToolActionCatalog} 会把它们折叠成一条 descriptor，
 * 且只保留基础版的描述——深度版的名字与适用场景对规划模型<b>完全不可见</b>，
 * 于是「要不要查负载/网络」这个本该由规划解决的问题，被降级成工具选择器拿一句话去猜。
 * 拆成独立 action 后，规划模型能直接看到两档差异并自行选择；执行侧因为候选唯一，
 * 选择器走 single 短路，反而少一次模型调用（ADR-010）。
 * <p>
 * 输入契约与基础版保持一致（serverId 可选）。
 * <p>
 * 符合 AP-015: Tool 负责提供具体能力
 * 符合 AP-033: Action 与 Tool 分离
 */
@Slf4j
public class QueryMetricDeepTool implements Tool {

    @Override
    public String getAction() {
        return "QUERY_METRIC_DEEP";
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
                .description("查询 CPU、内存、磁盘、系统负载、网络流量、进程数与近期采样")
                .whenToUse("提到负载 / 网络 / 流量 / 进程数 / 全面体检 / 看全部指标，或要排查到底哪里慢")
                .whenNotToUse("只问 CPU、内存、磁盘，且没有要求看全部指标")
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
