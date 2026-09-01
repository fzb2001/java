package com.example.miniaagent.tool.demo;

import com.example.miniaagent.tool.Tool;
import com.example.miniaagent.tool.model.ToolMetadata;
import lombok.extern.slf4j.Slf4j;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 查询服务器指标 Tool
 * <p>
 * 能力单元：QUERY_METRIC（属于 "metric-analysis" 能力域）
 * <p>
 * V1 示例 Tool：根据 serverId 返回内存中模拟的服务器指标数据（CPU / 内存 / 磁盘 / 状态），
 * 用于打通"Action → Capability → Tool"的执行链路，无外部依赖。
 * <p>
 * 输入：serverId（可选），缺省使用默认服务器 server-001
 * 输出：Map 包含 serverId / hostname / cpu / mem / disk / status
 * <p>
 * 符合 AP-015: Tool 负责提供具体能力
 * 符合 AP-033: Action 与 Tool 分离
 */
@Slf4j
public class QueryMetricTool implements Tool {

    /**
     * 默认服务器 ID
     */
    public static final String DEFAULT_SERVER_ID = "server-001";

    @Override
    public String getAction() {
        return "QUERY_METRIC";
    }

    @Override
    public ToolMetadata getMetadata() {
        return ToolMetadata.builder()
                .toolId("query-metric")
                .name("查询服务器指标")
                .type("METRIC_QUERY")
                .description("查询指定服务器的 CPU、内存、磁盘等实时指标")
                .inputSchema(Map.of(
                        "serverId", "String，服务器ID（可选，默认 " + DEFAULT_SERVER_ID + "）"))
                .outputSchema(Map.of(
                        "serverId", "String，服务器ID",
                        "hostname", "String，主机名",
                        "cpu", "int，CPU使用率%",
                        "mem", "int，内存使用率%",
                        "disk", "int，磁盘使用率%",
                        "status", "String，健康状态 NORMAL/WARNING/CRITICAL"))
                .permission("DEVICE_READ")
                .build();
    }

    @Override
    public Object execute(Map<String, Object> input) {
        String serverId = DEFAULT_SERVER_ID;
        if (input != null && input.get("serverId") != null) {
            serverId = String.valueOf(input.get("serverId"));
        }
        log.info("QueryMetricTool executing: serverId={}", serverId);

        // V1 模拟数据：不同服务器返回不同的指标，server-001 模拟异常（CPU 高）
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("serverId", serverId);

        if ("server-002".equals(serverId)) {
            result.put("hostname", "app-server-002");
            result.put("cpu", 42);
            result.put("mem", 58);
            result.put("disk", 63);
            result.put("status", "NORMAL");
        } else if ("server-003".equals(serverId)) {
            result.put("hostname", "db-server-003");
            result.put("cpu", 71);
            result.put("mem", 88);
            result.put("disk", 76);
            result.put("status", "WARNING");
        } else {
            // server-001（默认）：CPU 95%，模拟异常场景
            result.put("hostname", "web-server-001");
            result.put("cpu", 95);
            result.put("mem", 82);
            result.put("disk", 55);
            result.put("status", "CRITICAL");
        }

        return result;
    }
}
