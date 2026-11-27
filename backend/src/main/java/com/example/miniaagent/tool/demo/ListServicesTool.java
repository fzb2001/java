package com.example.miniaagent.tool.demo;

import com.example.miniaagent.tool.Tool;
import com.example.miniaagent.tool.model.ToolMetadata;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Map;

/**
 * 查询服务清单 Tool
 * <p>
 * 能力单元：LIST_SERVICES（属于 "service-topology" 能力域）
 * <p>
 * 与 {@link ListServersTool} 的分工：服务器是"机器视角"，服务是"业务视角"。
 * 排查"订单变慢"时先要知道有哪些服务、谁依赖谁，才能判断该往下游查还是往上游查；
 * 用户口里的"订单服务"也要先映射到部署机器，后续的指标查询才有 serverId 可用。
 * <p>
 * 符合 AP-015: Tool 负责提供具体能力
 * 符合 AP-033: Action 与 Tool 分离
 */
@Slf4j
public class ListServicesTool implements Tool {

    @Override
    public String getAction() {
        return "LIST_SERVICES";
    }

    @Override
    public ToolMetadata getMetadata() {
        return ToolMetadata.builder()
                .toolId("list-services")
                .name("查询服务清单")
                .type("TOPOLOGY_READ")
                .description("列出所有服务、部署机器、负责人、当前状态与依赖关系")
                .whenToUse("用户用业务名字说问题（订单/门户/数据库），需要先定位是哪个服务、部署在哪台机器、依赖谁")
                .whenNotToUse("已经知道具体 serverId 且问题只涉及单机指标")
                .inputSchema(Map.of())
                .outputSchema(Map.of(
                        "count", "int，服务数",
                        "services", "List<Object>，每项含 name/displayName/server/owner/status/version/instanceCount/dependencies"))
                .permission("DEVICE_READ")
                .build();
    }

    @Override
    public Object execute(Map<String, Object> input) {
        log.info("ListServicesTool executing");
        return OpsFixtures.services();
    }

    /**
     * 供测试断言使用：清单里实际注册的服务名
     */
    static List<String> serviceNames() {
        return List.of("portal-web", "order-service", "mysql-primary", "redis-cache");
    }
}
