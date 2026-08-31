package com.example.miniaagent.event;

import com.example.miniaagent.planner.model.PlanStep;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 步骤开始事件
 * <p>
 * 当 PlanStep 开始执行时发布此事件。
 * <p>
 * 符合 AP-028: 状态变化必须可观察
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class PlanStepStartedEvent extends Event {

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
     * 计划步骤
     */
    private PlanStep planStep;

    /**
     * 创建步骤开始事件
     *
     * @param planId   计划 ID
     * @param planStep 计划步骤
     * @param traceId  追踪 ID
     */
    public PlanStepStartedEvent(String planId, PlanStep planStep, String traceId) {
        super("PLAN_STEP_STARTED", traceId);
        this.planId = planId;
        this.stepId = planStep.getStepId();
        this.stepName = planStep.getName();
        this.action = planStep.getAction();
        this.planStep = planStep;
    }
}