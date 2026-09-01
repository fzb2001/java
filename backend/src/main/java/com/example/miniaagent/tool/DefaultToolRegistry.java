package com.example.miniaagent.tool;

import com.example.miniaagent.tool.model.Capability;
import com.example.miniaagent.tool.model.CapabilityMetadata;
import com.example.miniaagent.tool.model.ToolMetadata;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tool Registry 默认实现
 * <p>
 * 以 Capability 为一级管理对象（ADR-001）：
 * Map&lt;capabilityId, Capability&gt;，Capability 内部持有 Tool 集合。
 * <p>
 * 注册采用显式 {@link #registerCapability(Capability)}（V1 开发人员手工注册，ADR-006），
 * 不做自动收集；接口抽象为 Tool Registration，为未来自动发现 / MCP 保留扩展（ADR-007）。
 * <p>
 * 本实现只负责管理、匹配、定位（ADR-009），不做选择决策。
 */
@Slf4j
@Component
public class DefaultToolRegistry implements ToolRegistry {

    private final Map<String, Capability> capabilityMap = new ConcurrentHashMap<>();

    @Override
    public void registerCapability(Capability capability) {
        if (capability == null || capability.getMetadata() == null) {
            throw new IllegalArgumentException("Capability and its metadata must not be null");
        }
        String capabilityId = capability.getMetadata().getCapabilityId();
        capabilityMap.put(capabilityId, capability);
        log.info("Registered capability: {} ({}), tools: {}",
                capabilityId, capability.getMetadata().getName(), capability.getTools().size());
    }

    @Override
    public Capability getCapability(String capabilityId) {
        return capabilityMap.get(capabilityId);
    }

    @Override
    public List<Capability> getCapabilities() {
        return new ArrayList<>(capabilityMap.values());
    }

    @Override
    public List<CapabilityMetadata> matchCapabilities(String action) {
        if (action == null) {
            return List.of();
        }
        return capabilityMap.values().stream()
                .filter(cap -> cap.getTools().stream()
                        .anyMatch(t -> action.equalsIgnoreCase(t.getAction())))
                .map(Capability::getMetadata)
                .toList();
    }

    @Override
    public List<ToolMetadata> getToolMetadata(String capabilityId, String action) {
        Capability capability = capabilityMap.get(capabilityId);
        if (capability == null) {
            return List.of();
        }
        return capability.getTools().stream()
                .filter(t -> action == null || action.equalsIgnoreCase(t.getAction()))
                .map(Tool::getMetadata)
                .toList();
    }

    @Override
    public Tool resolveTool(String capabilityId, String toolId) {
        Capability capability = capabilityMap.get(capabilityId);
        if (capability == null) {
            return null;
        }
        return capability.findTool(toolId);
    }

    @Override
    public boolean hasCapability(String capabilityId) {
        return capabilityMap.containsKey(capabilityId);
    }
}
