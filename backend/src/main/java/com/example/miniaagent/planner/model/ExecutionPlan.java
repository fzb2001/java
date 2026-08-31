package com.example.miniaagent.planner.model;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * ExecutionPlan（执行计划）
 * <p>
 * ExecutionPlan 是 Agent Runtime 中的核心领域对象。
 * 它不是 Planner 的私有对象，而是整个 Runtime 执行流程中的核心数据模型。
 * <p>
 * ExecutionPlan 可以理解为：一次 Agent 任务的执行蓝图。
 * 类似建筑设计中的施工图，描述建造目标、建造步骤、施工顺序，但不会自己施工。
 * <p>
 * 职责：
 * 1. 描述任务目标（Goal）
 * 2. 描述执行结构（Execution Structure）- 包含多个 PlanStep
 * 3. 保存执行状态（Execution Status）
 * 4. 保存执行进度（Execution Progress）
 * <p>
 * 不负责任务执行、不负责具体执行方式、不负责生命周期管理。
 * <p>
 * 符合 AP-013: Planner 永远返回 ExecutionPlan
 * 符合 AP-017: ExecutionPlan 不负责执行
 * 符合 AP-033: ExecutionPlan Creator ≠ Owner
 * 符合 AP-034: Plan 与 State 概念分离
 */
@Data
public class ExecutionPlan {

    /**
     * 计划唯一ID，用于唯一标识一次执行计划
     */
    private String planId;

    /**
     * 计划名称
     */
    private String name;

    /**
     * 任务目标，表示本次任务最终需要完成的目标
     */
    private String goal;

    /**
     * 执行步骤列表，Runtime 真正执行的数据来源
     */
    private List<PlanStep> steps = new ArrayList<>();

    /**
     * 当前计划状态，CREATED → RUNNING → STEP_EXECUTING → REFLECTION → FINISHED
     */
    private PlanStatus status;

    /**
     * 当前执行步骤，用于 Pipeline 调度、任务恢复、状态展示
     */
    private Integer currentStep;

    /**
     * 最终执行结果
     */
    private Object result;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

    /**
     * 更新时间
     */
    private LocalDateTime updateTime;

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

    /**
     * 获取当前待执行的 PlanStep（文档 §7 约定接口）
     * <p>
     * 与 {@code getCurrentStep()} 返回 Integer 索引的方法构成重载：
     * - {@code getCurrentStep()} 返回 Integer（当前索引）
     * - {@code getCurrentStepObj()} 返回 PlanStep（当前步骤对象）
     *
     * @return 当前步骤对象，若超出范围返回 null
     */
    public PlanStep getCurrentStepObj() {
        if (steps == null || currentStep == null || currentStep < 0 || currentStep >= steps.size()) {
            return null;
        }
        return steps.get(currentStep);
    }

    /**
     * 更新时间戳
     */
    public void touch() {
        this.updateTime = LocalDateTime.now();
    }
}