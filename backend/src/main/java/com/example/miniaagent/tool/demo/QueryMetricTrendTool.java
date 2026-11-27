package com.example.miniaagent.tool.demo;

import com.example.miniaagent.tool.Tool;
import com.example.miniaagent.tool.model.ToolMetadata;
import lombok.extern.slf4j.Slf4j;

import java.util.Map;

/**
 * 查询指标趋势 Tool
 * <p>
 * 能力单元：QUERY_METRIC_TREND（属于 "metric-analysis" 能力域）
 * <p>
 * 与 {@link QueryMetricTool} 的边界：那个回答"现在多少"，这个回答"在变好还是变坏"。
 * 当前值 88% 可能已经稳住了，也可能是 20 分钟内从 60% 爬上来的——处置优先级完全不同，
 * 而单点快照看不出斜率，所以趋势必须是独立 action，不能塞进基础查询的输出里。
 * <p>
 * 符合 AP-015: Tool 负责提供具体能力
 * 符合 AP-033: Action 与 Tool 分离
 */
@Slf4j
public class QueryMetricTrendTool implements Tool {

    /**
     * 默认窗口（分钟）：够覆盖一次故障的发酵过程，又不至于拉回半天数据
     */
    private static final int DEFAULT_WINDOW_MINUTES = 60;

    @Override
    public String getAction() {
        return "QUERY_METRIC_TREND";
    }

    @Override
    public ToolMetadata getMetadata() {
        return ToolMetadata.builder()
                .toolId("query-metric-trend")
                .name("查询指标趋势")
                .type("METRIC_QUERY")
                .description("查询一段时间窗内的 CPU/内存/iowait/QPS/连接数采样，给出均值、峰值、变化方向与越线情况")
                .whenToUse("需要判断指标是在恶化还是恢复、什么时候开始异常、是否已越阈值；或怀疑容量/连接数在爬升")
                .whenNotToUse("只问某个时刻的数值（用 QUERY_METRIC）；需要负载/网络/进程数（用 QUERY_METRIC_DEEP）")
                .inputSchema(Map.of(
                        "serverId", "String，服务器ID或服务名（可选，默认 " + OpsFixtures.DEFAULT_SERVER_ID + "）",
                        "windowMinutes", "int，回看分钟数，1-360（可选，默认 60）"))
                .outputSchema(Map.of(
                        "serverId", "String，服务器ID",
                        "windowMinutes", "int，实际窗口",
                        "stepMinutes", "int，采样间隔",
                        "summary", "Object，含 cpuAvg/cpuPeak/memAvg/memPeak/qpsStart/qpsEnd/direction/breaches",
                        "samples", "List<Object>，采样点序列"))
                .permission("DEVICE_READ")
                .build();
    }

    @Override
    public Object execute(Map<String, Object> input) {
        String serverId = input == null ? null : asText(input.get("serverId"));
        int window = input == null ? 0 : toInt(input.get("windowMinutes"));
        log.info("QueryMetricTrendTool executing: serverId={}, windowMinutes={}", serverId, window);
        return OpsFixtures.trend(serverId, window <= 0 ? DEFAULT_WINDOW_MINUTES : window);
    }

    private String asText(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private int toInt(Object value) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return value == null ? 0 : Integer.parseInt(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
