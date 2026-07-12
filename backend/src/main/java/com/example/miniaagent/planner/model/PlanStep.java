package com.example.miniaagent.planner.model;

import lombok.Data;

import java.util.Map;

/**
 * 计划步骤
 * <p>
 * 表示执行计划中的一个具体步骤。
 */
@Data
public class PlanStep {

    /**
     * 步骤 ID
     */
    private String id;

    /**
     * 步骤名称
     */
    private String name;

    /**
     * 步骤描述
     */
    private String description;

    /**
     * 步骤类型（如：PLANNER、TOOL、LLM、MEMORY 等）
     */
    private String stepType;

    /**
     * 步骤参数
     */
    private Map<String, Object> parameters;

    /**
     * 是否为关键步骤（失败则整个计划失败）
     */
    private Boolean critical;

    /**
     * 重试次数
     */
    private Integer retryCount;

    /**
     * 超时时间（毫秒）
     */
    private Long timeout;

    /**
     * 前置步骤 ID（用于定义执行顺序）
     */
    private String preStepId;

    /**
     * 下一步骤 ID（成功后执行）
     */
    private String nextStepId;

    /**
     * 失败时的步骤 ID
     */
    private String failStepId;
}