package com.example.miniaagent.tool;

/**
 * 工具选择结果
 * <p>
 * 除 toolId 外，显式携带"为什么选它"与"谁做的决定"，
 * 让选择过程可审计、可在执行历史中回放。
 *
 * @param toolId 选中的工具 ID
 * @param reason 选择理由（规则或模型给出）
 * @param source 决策来源：single / rule / llm / fallback
 */
public record ToolSelection(String toolId, String reason, String source) {

    public static final String SOURCE_SINGLE = "single";
    public static final String SOURCE_RULE = "rule";
    public static final String SOURCE_LLM = "llm";
    public static final String SOURCE_FALLBACK = "fallback";

    /**
     * 候选唯一，无需决策
     */
    public static ToolSelection single(String toolId) {
        return new ToolSelection(toolId, "候选唯一，无需选择", SOURCE_SINGLE);
    }

    /**
     * 规则选择器给出
     */
    public static ToolSelection rule(String toolId, String reason) {
        return new ToolSelection(toolId, reason, SOURCE_RULE);
    }

    /**
     * LLM 给出
     */
    public static ToolSelection llm(String toolId, String reason) {
        return new ToolSelection(toolId, reason, SOURCE_LLM);
    }

    /**
     * LLM 失败后回退规则选择
     */
    public static ToolSelection fallback(String toolId, String reason) {
        return new ToolSelection(toolId, reason, SOURCE_FALLBACK);
    }
}
