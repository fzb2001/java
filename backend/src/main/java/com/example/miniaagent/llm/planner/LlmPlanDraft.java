package com.example.miniaagent.llm.planner;

import lombok.Data;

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
     * <p>
     * 刻意不给默认值：解析时要区分两种语义——
     * <ul>
     *   <li>字段缺失 / 显式 null → {@code null}：模型没按契约回答，属脏输出</li>
     *   <li>显式空数组 {@code []} → 空列表：模型明确表示本次不需要调用工具</li>
     * </ul>
     * 若这里初始化为 {@code new ArrayList<>()}，两者就无法区分，
     * 一段恰好能解析成 JSON 的乱码会被当成「不需要工具」。
     */
    private List<Step> steps;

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
