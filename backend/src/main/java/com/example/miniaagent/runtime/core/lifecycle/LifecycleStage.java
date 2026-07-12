package com.example.miniaagent.runtime.core.lifecycle;

/**
 * Runtime 生命周期阶段枚举
 * <p>
 * 定义 Agent 执行过程中的生命周期阶段。
 */
public enum LifecycleStage {

    /**
     * 初始化阶段
     */
    INITIALIZED("initialized", "初始化完成"),

    /**
     * 启动阶段
     */
    STARTED("started", "已启动"),

    /**
     * 执行阶段
     */
    EXECUTING("executing", "执行中"),

    /**
     * 完成阶段
     */
    FINISHED("finished", "已完成"),

    /**
     * 失败阶段
     */
    FAILED("failed", "执行失败"),

    /**
     * 取消阶段
     */
    CANCELLED("cancelled", "已取消");

    private final String code;
    private final String description;

    LifecycleStage(String code, String description) {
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