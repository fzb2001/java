package com.example.miniaagent.event;

import com.example.miniaagent.planner.model.PlanStep;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 步骤完成事件
 * <p>
 * 当 PlanStep 执行完成时发布此事件。
 * <p>
 * 符合 AP-028: 状态变化必须可观察
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class PlanStepCompletedEvent extends Event {

    /**
     * 计划 ID
     */
    private String planId;

    /**
     * 步骤 ID
     */
    private String stepId;

    /**
     * 步骤名称
     */
    private String stepName;

    /**
     * 步骤动作
     */
    private String action;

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
     * 耗时（毫秒）
     */
    private long duration;

    /**
     * 计划步骤
     */
    private PlanStep planStep;

    /**
     * 创建步骤完成事件
     *
     * @param planId      计划 ID
     * @param planStep    计划步骤
     * @param success     是否成功
     * @param result      执行结果
     * @param errorMessage 错误信息
     * @param duration    耗时（毫秒）
     * @param traceId     追踪 ID
     */
    public PlanStepCompletedEvent(String planId, PlanStep planStep, boolean success, Object result,
                                   String errorMessage, long duration, String traceId) {
        super("PLAN_STEP_COMPLETED", traceId);
        this.planId = planId;
        this.stepId = planStep.getStepId();
        this.stepName = planStep.getName();
        this.action = planStep.getAction();
        this.success = success;
        this.result = result;
        this.errorMessage = errorMessage;
        this.duration = duration;
        this.planStep = planStep;
    }
}