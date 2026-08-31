package com.example.miniaagent.planner.model;

/**
 * 计划步骤状态枚举
 * <p>
 * 定义 PlanStep 在执行过程中的状态。
 * <p>
 * 生命周期：PENDING → RUNNING → SUCCESS 或 FAILED
 */
public enum PlanStepStatus {

    /**
     * 待执行
     */
    PENDING("pending", "待执行"),

    /**
     * 执行中
     */
    RUNNING("running", "执行中"),

    /**
     * 执行成功
     */
    SUCCESS("success", "执行成功"),

    /**
     * 执行失败
     */
    FAILED("failed", "执行失败"),

    /**
     * 已跳过
     */
    SKIPPED("skipped", "已跳过");

    private final String code;
    private final String description;

    PlanStepStatus(String code, String description) {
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