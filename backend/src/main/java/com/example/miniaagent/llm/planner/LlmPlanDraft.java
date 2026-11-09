package com.example.miniaagent.llm.planner;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * LLM 计划的原始结构
 * <p>
 * 只用于承接模型返回的 JSON，不直接进入领域层；
 * 由 {@link PlanResponseParser} 校验并转换为 ExecutionPlan。
 */
@Data
public class LlmPlanDraft {

    /**
     * 计划名称
     */
    private String name;

    /**
     * 任务目标
     */
    private String goal;

    /**
     * 步骤列表
     */
    private List<Step> steps = new ArrayList<>();

    /**
     * 单个步骤
     */
    @Data
    public static class Step {

        private String stepId;

        private String name;

        private String description;

        private String action;

        /**
         * 键为 Tool 入参名，值为 RuntimeData 中的 JsonPath（如 $.serverMetrics）
         */
        private Map<String, String> inputMapping;

        /**
         * 本步结果写入 RuntimeData 的键
         */
        private String outputKey;
    }
}
