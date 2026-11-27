package com.example.miniaagent.tool.demo;

import com.example.miniaagent.tool.Tool;
import com.example.miniaagent.tool.model.ToolMetadata;
import lombok.extern.slf4j.Slf4j;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 查询服务运行态 Tool
 * <p>
 * 能力单元：QUERY_SERVICE_STATUS（属于 "service-topology" 能力域）
 * <p>
 * 回答的是"这个服务现在什么状态、它的依赖有没有跟着坏"。
 * 关键价值在依赖段的延迟：机器自身指标正常但服务慢，问题往往在下游，
 * 只看本机 CPU/内存会得出"一切正常"的错误结论。
 * <p>
 * 符合 AP-015: Tool 负责提供具体能力
 * 符合 AP-033: Action 与 Tool 分离
 */
@Slf4j
public class QueryServiceStatusTool implements Tool {

    @Override
    public String getAction() {
        return "QUERY_SERVICE_STATUS";
    }

    @Override
    public ToolMetadata getMetadata() {
        return ToolMetadata.builder()
                .toolId("query-service-status")
                .name("查询服务运行态")
                .type("SERVICE_READ")
                .description("查询指定服务的实例状态、依赖健康度、最近发布与入口延迟")
                .whenToUse("已经知道服务名，要判断它是自身异常还是被下游拖累；或要确认最近有没有发布变更")
                .whenNotToUse("还不知道有哪些服务（先用 LIST_SERVICES）；或要看具体的报错内容（用 QUERY_LOGS）")
                .inputSchema(Map.of(
                        "service", "String，服务名，如 order-service"))
                .outputSchema(Map.of(
                        "service", "String，服务名",
                        "server", "String，部署服务器ID",
                        "status", "String，HEALTHY/DEGRADED/CRITICAL",
                        "p99Ms", "int，入口 P99 延迟",
                        "errorRate", "double，错误率",
                        "instances", "List<Object>，实例列表",
                        "dependencies", "List<Object>，依赖及其状态与延迟",
                        "lastDeploy", "String，最近一次发布"))
                .permission("SERVICE_READ")
                .build();
    }

    @Override
    public Object execute(Map<String, Object> input) {
        Object raw = input == null ? null : input.get("service");
        if (raw == null || String.valueOf(raw).isBlank()) {
            // 不猜默认服务：猜错会让整条排查建立在错误对象上，显式失败反而能被反思机制接住
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("error", "缺少 service 参数，无法确定要查哪个服务");
            return result;
        }
        String service = String.valueOf(raw).trim();
        log.info("QueryServiceStatusTool executing: service={}", service);
        return OpsFixtures.serviceStatus(service);
    }
}
