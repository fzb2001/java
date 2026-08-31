package com.example.miniaagent.tool;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Tool 注册中心默认实现
 * <p>
 * 通过 Spring 的 @Autowired List<Tool> 自动收集所有实现 Tool 接口的 Bean。
 * 新增 Tool 只需添加 @Component 注解，无需修改此处代码。
 */
@Slf4j
@Component
public class DefaultToolRegistry implements ToolRegistry {

    private final Map<String, Tool> toolMap = new HashMap<>();

    private final List<Tool> tools;

    @Autowired
    public DefaultToolRegistry(List<Tool> tools) {
        this.tools = tools;
    }

    @PostConstruct
    public void init() {
        log.info("========== ToolRegistry Initialized ==========");
        for (Tool tool : tools) {
            registerTool(tool);
        }
        log.info("Total registered tools: {}", toolMap.size());
        log.info("========== ToolRegistry Ready ==========");
    }

    @Override
    public Tool getTool(String action) {
        if (action == null) {
            return null;
        }
        return toolMap.get(action.toUpperCase());
    }

    @Override
    public void registerTool(Tool tool) {
        String action = tool.getAction().toUpperCase();
        log.info("Registering tool: {}", action);
        toolMap.put(action, tool);
    }

    @Override
    public boolean hasTool(String action) {
        if (action == null) {
            return false;
        }
        return toolMap.containsKey(action.toUpperCase());
    }
}