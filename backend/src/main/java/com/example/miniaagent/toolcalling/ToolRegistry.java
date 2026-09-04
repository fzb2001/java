package com.example.miniaagent.toolcalling;

import java.util.List;

/**
 * ToolRegistry：Tool 统一管理入口
 * <p>
 * 同时管理两份 Map：ToolDefinition（能力描述，给 LLM）+ Tool（能力执行对象，给执行器）。
 * LLM 只接触 ToolDefinition，不接触 Tool。
 */
public interface ToolRegistry {

    /** 注册一个 Tool（同时登记其 ToolDefinition） */
    void register(Tool tool);

    /** 按 code 获取 Tool 执行对象 */
    Tool getTool(String code);

    /** 按 code 获取能力描述 */
    ToolDefinition getDefinition(String code);

    /** 获取全部能力描述（供 LLM Request 组装 tools） */
    List<ToolDefinition> getDefinitions();

    /** 移除工具 */
    void remove(String code);
}
