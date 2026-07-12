package com.example.miniaagent.planner.model;

/**
 * 计划类型枚举
 * <p>
 * 定义 Agent 执行计划的类型。
 */
public enum PlanType {

    /**
     * 简单计划：直接执行
     */
    SIMPLE("simple", "简单计划"),

    /**
     * 分步计划：拆分为多个步骤
     */
    STEP_BY_STEP("step_by_step", "分步计划"),

    /**
     * 递归计划：递归处理子任务
     */
    RECURSIVE("recursive", "递归计划"),

    /**
     * 并行计划：多个步骤并行执行
     */
    PARALLEL("parallel", "并行计划"),

    /**
     * 条件计划：根据条件选择执行路径
     */
    CONDITIONAL("conditional", "条件计划"),

    /**
     * 循环计划：重复执行直到满足条件
     */
    LOOP("loop", "循环计划");

    private final String code;
    private final String description;

    PlanType(String code, String description) {
        this.code = code;
        this.description = description;
    }

    public String getCode() {
        return code;
    }

    public String getDescription() {
        return description;
    }
}