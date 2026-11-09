package com.example.miniaagent.tool;

import com.example.miniaagent.planner.port.ActionCatalog;
import com.example.miniaagent.planner.port.ActionDescriptor;
import com.example.miniaagent.tool.model.Capability;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 能力目录适配器
 * <p>
 * 把 ToolRegistry 中已注册的 Tool 汇总成 Planner 可用的 action 列表，
 * 实现 Planner 侧定义的 {@link ActionCatalog} 端口（依赖倒置）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ToolActionCatalog implements ActionCatalog {

    private final ToolRegistry toolRegistry;

    @Override
    public List<ActionDescriptor> listActions() {
        Map<String, String> actions = new LinkedHashMap<>();
        List<Capability> capabilities = toolRegistry.getCapabilities();
        if (capabilities == null || capabilities.isEmpty()) {
            return List.of();
        }

        for (Capability capability : capabilities) {
            if (capability == null || capability.getTools() == null) {
                continue;
            }
            for (Tool tool : capability.getTools()) {
                if (tool == null || !StringUtils.hasText(tool.getAction())) {
                    continue;
                }
                String description = tool.getMetadata() != null && tool.getMetadata().getDescription() != null
                        ? tool.getMetadata().getDescription()
                        : "";
                // 同一 action 可能有多个 Tool 实现，只保留一条描述
                actions.putIfAbsent(tool.getAction(), description);
            }
        }

        return actions.entrySet().stream()
                .map(entry -> new ActionDescriptor(entry.getKey(), entry.getValue()))
                .toList();
    }
}
