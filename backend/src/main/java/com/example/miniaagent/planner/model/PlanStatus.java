package com.example.miniaagent.planner.model;

/**
 * 执行计划状态枚举
 * <p>
 * 定义 ExecutionPlan 在生命周期中的状态。
 * <p>
 * 完整生命周期：
 * CREATED → RUNNING → STEP_EXECUTING → REFLECTION → FINISHED
 * <p>
 * 符合 AP-010: ExecutionPlan 是执行核心对象（状态是计划的一部分）
 */
public enum PlanStatus {

    /**
     * 计划已创建，尚未开始执行
     */
    CREATED("created", "已创建"),

    /**
     * 计划正在执行中
     */
    RUNNING("running", "执行中"),

    /**
     * 计划正在执行步骤
     */
    STEP_EXECUTING("step_executing", "步骤执行中"),

    /**
     * 计划处于反思阶段
     */
    REFLECTION("reflection", "反思中"),

    /**
     * 计划执行成功完成
     */
    FINISHED("finished", "已完成"),

    /**
     * 计划执行失败
     */
    FAILED("failed", "执行失败");

    private final String code;
    private final String description;

    PlanStatus(String code, String description) {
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