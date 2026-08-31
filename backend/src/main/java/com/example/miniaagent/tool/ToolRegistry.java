package com.example.miniaagent.tool;

/**
 * Tool 注册中心接口
 * <p>
 * 负责管理和查找 Tool。
 * Pipeline 通过 action 从 ToolRegistry 中查找对应的 Tool 实现。
 * <p>
 * 符合 AP-015: Tool 负责提供具体能力
 * 符合 AP-033: Action 与 Tool 分离
 */
public interface ToolRegistry {

    /**
     * 根据 action 获取 Tool
     *
     * @param action 能力标识
     * @return Tool 实现，如果不存在则返回 null
     */
    Tool getTool(String action);

    /**
     * 注册 Tool
     *
     * @param tool 要注册的 Tool
     */
    void registerTool(Tool tool);

    /**
     * 判断是否存在指定 action 的 Tool
     *
     * @param action 能力标识
     * @return 是否存在
     */
    boolean hasTool(String action);
}