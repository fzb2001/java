package com.example.miniaagent.planner.model;

import lombok.Data;

import java.lang.Thread.State;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 执行计划
 * <p>
 * 表示 Agent 执行任务的完整计划，包含多个步骤。
 */
@Data
public class ExecutionPlan {

    /**
     * 计划 ID
     */
    private String planId;

    /**
     * 计划名称
     */
    private String name;


    /** 
     * 计划状态
     */
     private State state;

    /**
     * 计划描述
     */
    private String description;

    /**
     * 计划类型
     */
    private PlanType planType;

    /**
     * 计划步骤列表
     */
    private List<PlanStep> steps = new ArrayList<>();

    /**
     * 计划目标
     */
    private String goal;


    /**
     * 添加步骤
     *
     * @param step 计划步骤
     * @return 执行计划
     */
    public ExecutionPlan addStep(PlanStep step) {
        if (steps == null) {
            steps = new ArrayList<>();
        }
        steps.add(step);
        return this;
    }

    /**
     * 获取步骤数量
     *
     * @return 步骤数量
     */
    public int getStepCount() {
        return steps != null ? steps.size() : 0;
    }
}