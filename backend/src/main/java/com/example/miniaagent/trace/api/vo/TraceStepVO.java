package com.example.miniaagent.trace.api.vo;

import com.example.miniaagent.trace.domain.ExecutionStep;
import lombok.Builder;
import lombok.Data;

/**
 * 单步轨迹 VO
 * <p>
 * 入参 / 出参以 JSON 字符串原样返回，不在服务端二次解析：
 * 前端要展示的是「结构长什么样」，解析失败也不该让整个接口 500。
 */
@Data
@Builder
public class TraceStepVO {

    private Integer stepIndex;
    private String stepId;
    private String name;
    private String action;
    private String toolName;
    private String selectionReason;
    private String selectionSource;
    private String inputJson;
    private String outputJson;
    private Boolean success;
    private String errorMessage;
    private Long durationMs;
    private String reflection;
    private Integer retryCount;

    public static TraceStepVO from(ExecutionStep step) {
        return TraceStepVO.builder()
                .stepIndex(step.getStepIndex())
                .stepId(step.getStepId())
                .name(step.getName())
                .action(step.getAction())
                .toolName(step.getToolName())
                .selectionReason(step.getSelectionReason())
                .selectionSource(step.getSelectionSource())
                .inputJson(step.getInputJson())
                .outputJson(step.getOutputJson())
                .success(step.getSuccess())
                .errorMessage(step.getErrorMessage())
                .durationMs(step.getDurationMs())
                .reflection(step.getReflection())
                .retryCount(step.getRetryCount())
                .build();
    }
}
