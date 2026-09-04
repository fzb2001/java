package com.example.miniaagent.toolcalling;

/**
 * 工具业务分类（V1 仅作为语义标签，不参与执行逻辑）
 */
public enum ToolType {
    /** 查询类（只读查询） */
    QUERY,
    /** 动作类（执行操作） */
    ACTION,
    /** 计算类 */
    CALCULATE,
    /** 搜索类 */
    SEARCH
}
