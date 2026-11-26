package com.example.miniaagent.trace.api.vo;

import com.example.miniaagent.trace.domain.ExecutionTrace;
import com.example.miniaagent.trace.domain.TraceDetail;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 轨迹详情 VO：汇总行 + 完整步骤
 */
@Data
@Builder
public class TraceDetailVO {

    private String traceId;
    private String conversationId;
    private String chainId;
    private Long agentId;
    private String userInput;
    private String planId;
    private String goal;
    private String status;
    private Boolean success;
    private String errorMessage;
    private Integer stepCount;
    private Long durationMs;
    private String modelName;
    private Integer promptTokens;
    private Integer completionTokens;
    private LocalDateTime createTime;
    private List<TraceStepVO> steps;

    public static TraceDetailVO from(TraceDetail detail) {
        ExecutionTrace trace = detail.trace();
        return TraceDetailVO.builder()
                .traceId(trace.getTraceId())
                .conversationId(trace.getConversationId())
                .chainId(trace.getChainId())
                .agentId(trace.getAgentId())
                .userInput(trace.getUserInput())
                .planId(trace.getPlanId())
                .goal(trace.getGoal())
                .status(trace.getStatus())
                .success(trace.getSuccess())
                .errorMessage(trace.getErrorMessage())
                .stepCount(trace.getStepCount())
                .durationMs(trace.getDurationMs())
                .modelName(trace.getModelName())
                .promptTokens(trace.getPromptTokens())
                .completionTokens(trace.getCompletionTokens())
                .createTime(trace.getCreateTime())
                .steps(detail.steps().stream().map(TraceStepVO::from).toList())
                .build();
    }
}
