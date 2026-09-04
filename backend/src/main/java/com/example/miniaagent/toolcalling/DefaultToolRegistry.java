package com.example.miniaagent.toolcalling;

import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * ToolRegistry 默认实现
 * <p>
 * V1 使用手动注册（register 显式调用），不做自动扫描。
 * 同时维护 ToolDefinition（给 LLM）与 Tool（给执行器）两份 Map。
 * <p>
 * 注意：本类不作为 Spring 组件自动扫描（避免与旧 tool 包 DefaultToolRegistry 冲突），
 * 由 {@code ToolCallingConfig} 显式 new + register 后注册为 Bean。
 */
@Slf4j
public class DefaultToolRegistry implements ToolRegistry {

    private final Map<String, ToolDefinition> definitions = new ConcurrentHashMap<>();
    private final Map<String, Tool> tools = new ConcurrentHashMap<>();

    @Override
    public void register(Tool tool) {
        if (tool == null || tool.getDefinition() == null || tool.getDefinition().getCode() == null) {
            throw new IllegalArgumentException("Tool 及其 definition.code 不能为空");
        }
        String code = tool.getDefinition().getCode();
        if (tools.containsKey(code)) {
            throw new IllegalStateException("Tool already registered: " + code);
        }
        definitions.put(code, tool.getDefinition());
        tools.put(code, tool);
        log.info("Registered tool: {} ({})", code, tool.getDefinition().getName());
    }

    @Override
    public Tool getTool(String code) {
        return tools.get(code);
    }

    @Override
    public ToolDefinition getDefinition(String code) {
        return definitions.get(code);
    }

    @Override
    public List<ToolDefinition> getDefinitions() {
        return new ArrayList<>(definitions.values());
    }

    @Override
    public void remove(String code) {
        definitions.remove(code);
        tools.remove(code);
    }
}
