package com.example.miniaagent.tool.demo;

import com.example.miniaagent.tool.Tool;
import com.example.miniaagent.tool.model.ToolMetadata;
import lombok.extern.slf4j.Slf4j;

import java.util.Map;

/**
 * 查询集群服务器清单 Tool
 * <p>
 * 能力单元：LIST_SERVERS（属于 "service-topology" 能力域）
 * <p>
 * 排查的第一步通常是"这个集群里到底有哪些机器、哪台看起来不对"，
 * 没有这一步，模型只能从用户话里挑一个 serverId 猜着查。
 * <p>
 * 输出只含静态属性与最近一次采集的指标快照，不含趋势——趋势是 QUERY_METRIC_TREND 的职责。
 * <p>
 * 符合 AP-015: Tool 负责提供具体能力
 * 符合 AP-033: Action 与 Tool 分离
 */
@Slf4j
public class ListServersTool implements Tool {

    @Override
    public String getAction() {
        return "LIST_SERVERS";
    }

    @Override
    public ToolMetadata getMetadata() {
        return ToolMetadata.builder()
                .toolId("list-servers")
                .name("查询服务器清单")
                .type("TOPOLOGY_READ")
                .description("列出集群内所有服务器的角色、承载服务与最近一次指标快照")
                .whenToUse("用户没有明确指出是哪台机器，需要先看整体有没有异常节点；或要按角色筛选（web/app/db/cache）")
                .whenNotToUse("用户已经点名了 serverId；或问题只涉及一台机器的时序变化")
                .inputSchema(Map.of(
                        "role", "String，按角色过滤（web/app/db/cache，可选）",
                        "status", "String，按健康状态过滤（NORMAL/WARNING/CRITICAL，可选）"))
                .outputSchema(Map.of(
                        "count", "int，匹配台数",
                        "roleFilter", "String，实际生效的角色过滤条件",
                        "servers", "List<Object>，每台含 serverId/hostname/role/primaryService/cpu/mem/disk/status"))
                .permission("DEVICE_READ")
                .build();
    }

    @Override
    public Object execute(Map<String, Object> input) {
        String role = input == null ? null : asText(input.get("role"));
        String status = input == null ? null : asText(input.get("status"));
        log.info("ListServersTool executing: role={}, status={}", role, status);
        return OpsFixtures.servers(role, status);
    }

    private String asText(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}
