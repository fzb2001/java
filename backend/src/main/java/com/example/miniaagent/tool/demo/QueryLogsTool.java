package com.example.miniaagent.tool.demo;

import com.example.miniaagent.tool.Tool;
import com.example.miniaagent.tool.model.ToolMetadata;
import lombok.extern.slf4j.Slf4j;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 查询日志 Tool
 * <p>
 * 能力单元：QUERY_LOGS（属于 "observability" 能力域）
 * <p>
 * target 同时接受服务器 ID 与服务名：排查时人会用两种叫法，让工具归一化比在提示词里
 * 要求模型"必须传 serverId"更可靠。
 * <p>
 * 未知目标返回空集并附 note，不编造日志——多步诊断里"没有证据"本身是有价值的结论。
 * <p>
 * 符合 AP-015: Tool 负责提供具体能力
 * 符合 AP-033: Action 与 Tool 分离
 */
@Slf4j
public class QueryLogsTool implements Tool {

    @Override
    public String getAction() {
        return "QUERY_LOGS";
    }

    @Override
    public ToolMetadata getMetadata() {
        return ToolMetadata.builder()
                .toolId("query-logs")
                .name("检索运行日志")
                .type("LOG_READ")
                .description("检索指定服务器或服务最近的日志，可按级别过滤")
                .whenToUse("需要看到具体报错、超时栈、慢查询语句、连接池等待等只有日志里才有的细节")
                .whenNotToUse("只需要数值指标或用例耗时分布（用指标查询或 TRACE_REQUEST）")
                .inputSchema(Map.of(
                        "target", "String，服务器ID（server-003）或服务名（order-service）",
                        "level", "String，日志级别过滤 WARN/ERROR/INFO（可选，默认全部）",
                        "limit", "int，最多返回条数，1-50（可选，默认 20）"))
                .outputSchema(Map.of(
                        "target", "String，归一化后的目标",
                        "level", "String，实际生效的级别过滤",
                        "count", "int，命中条数",
                        "logs", "List<Object>，每项含 time/level/logger/message",
                        "note", "String，无匹配时的说明（可选）"))
                .permission("LOG_READ")
                .build();
    }

    @Override
    public Object execute(Map<String, Object> input) {
        Object rawTarget = input == null ? null : input.get("target");
        if (rawTarget == null || String.valueOf(rawTarget).isBlank()) {
            // 不默认到某台机器：日志错查到无关机器上，会直接污染后续的根因判断
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("count", 0);
            result.put("logs", java.util.List.of());
            result.put("note", "缺少 target 参数（服务器ID或服务名），无法检索日志");
            log.warn("QueryLogsTool: 未提供 target");
            return result;
        }
        String target = String.valueOf(rawTarget).trim();
        String level = input.get("level") == null ? null : String.valueOf(input.get("level"));
        int limit = toInt(input.get("limit"));
        log.info("QueryLogsTool executing: target={}, level={}, limit={}", target, level, limit);
        return OpsFixtures.logs(target, level, limit);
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
