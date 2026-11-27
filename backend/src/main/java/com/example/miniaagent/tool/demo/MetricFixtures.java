package com.example.miniaagent.tool.demo;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 服务器指标模拟数据
 * <p>
 * 供基础版与深度版查询 Tool 共享，保证两档返回的公共字段完全一致，
 * 避免"选了不同 Tool 导致下游分析结果不一致"。
 */
final class MetricFixtures {

    static final String DEFAULT_SERVER_ID = "server-001";

    private MetricFixtures() {
    }

    /**
     * 常用指标（基础版）
     */
    static Map<String, Object> basic(String serverId) {
        String id = normalize(serverId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("serverId", id);

        switch (id) {
            case "server-002" -> {
                result.put("hostname", "app-server-002");
                result.put("cpu", 42);
                result.put("mem", 58);
                result.put("disk", 63);
                result.put("status", "NORMAL");
            }
            case "server-003" -> {
                result.put("hostname", "db-server-003");
                result.put("cpu", 71);
                result.put("mem", 88);
                result.put("disk", 76);
                result.put("status", "WARNING");
            }
            case "server-004" -> {
                result.put("hostname", "cache-server-004");
                result.put("cpu", 23);
                result.put("mem", 44);
                result.put("disk", 31);
                result.put("status", "NORMAL");
            }
            default -> {
                result.put("hostname", "web-server-001");
                result.put("cpu", 95);
                result.put("mem", 82);
                result.put("disk", 55);
                result.put("status", "CRITICAL");
            }
        }
        return result;
    }

    /**
     * 全量指标（深度版）：在常用指标基础上增加负载、网络、进程数与近期采样
     */
    static Map<String, Object> deep(String serverId) {
        Map<String, Object> result = basic(serverId);
        String id = String.valueOf(result.get("serverId"));

        switch (id) {
            case "server-002" -> {
                result.put("load1", 0.8D);
                result.put("load5", 0.7D);
                result.put("networkIn", 32);
                result.put("networkOut", 18);
                result.put("processCount", 142);
                result.put("recentSamples", List.of(38, 40, 42));
            }
            case "server-003" -> {
                result.put("load1", 3.2D);
                result.put("load5", 2.9D);
                result.put("networkIn", 120);
                result.put("networkOut", 95);
                result.put("processCount", 210);
                result.put("recentSamples", List.of(66, 69, 71));
            }
            case "server-004" -> {
                result.put("load1", 0.4D);
                result.put("load5", 0.5D);
                result.put("networkIn", 60);
                result.put("networkOut", 45);
                result.put("processCount", 88);
                result.put("recentSamples", List.of(22, 23, 23));
            }
            default -> {
                result.put("load1", 6.8D);
                result.put("load5", 5.9D);
                result.put("networkIn", 210);
                result.put("networkOut", 180);
                result.put("processCount", 318);
                result.put("recentSamples", List.of(88, 92, 95));
            }
        }
        return result;
    }

    private static String normalize(String serverId) {
        return serverId == null || serverId.isBlank() ? DEFAULT_SERVER_ID : serverId;
    }
}
