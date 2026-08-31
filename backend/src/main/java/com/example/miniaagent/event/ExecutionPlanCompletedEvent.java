package com.example.miniaagent.event;

import com.example.miniaagent.planner.model.ExecutionPlan;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 计划完成事件
 * <p>
 * 当 ExecutionPlan 执行完成时发布此事件。
 * <p>
 * 符合 AP-028: 状态变化必须可观察
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ExecutionPlanCompletedEvent extends Event {

    /**
     * 计划 ID
     */
    private String planId;

    /**
     * 计划名称
     */
    private String planName;

    /**
     * 计划目标
     */
    private String goal;

    /**
     * 是否成功
     */
    private boolean success;

    /**
     * 执行结果
     */
    private Object result;

    /**
     * 错误信息（失败时）
     */
    private String errorMessage;

    /**
     * 总步骤数
     */
    private int totalSteps;

    /**
     * 完成步骤数
     */
    private int completedSteps;

    /**
     * 耗时（毫秒）
     */
    private long duration;

    /**
     * 执行计划
     */
    private ExecutionPlan executionPlan;

    /**
     * 创建计划完成事件
     *
     * @param executionPlan 执行计划
     * @param success       是否成功
     * @param result        执行结果
     * @param errorMessage  错误信息
     * @param duration      耗时（毫秒）
     * @param traceId       追踪 ID
     */
    public ExecutionPlanCompletedEvent(ExecutionPlan executionPlan, boolean success, Object result,
                                       String errorMessage, long duration, String traceId) {
        super("EXECUTION_PLAN_COMPLETED", traceId);
        this.planId = executionPlan.getPlanId();
        this.planName = executionPlan.getName();
        this.goal = executionPlan.getGoal();
        this.success = success;
        this.result = result;
        this.errorMessage = errorMessage;
        this.totalSteps = executionPlan.getStepCount();
        this.completedSteps = executionPlan.getCurrentStep() != null ? executionPlan.getCurrentStep() : 0;
        this.duration = duration;
        this.executionPlan = executionPlan;
    }
}