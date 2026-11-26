package com.example.miniaagent.trace.api.vo;

import com.example.miniaagent.trace.domain.ExecutionTrace;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 轨迹摘要 VO（列表场景，不含步骤与用户输入）
 */
@Data
@Builder
public class TraceSummaryVO {

    private String traceId;
    private String conversationId;
    /** 协作链 ID；单 Agent 执行为 null */
    private String chainId;
    private String planId;
    private String goal;
    private String status;
    private Boolean success;
    private String errorMessage;
    private Integer stepCount;
    private Long durationMs;
    private LocalDateTime createTime;

    public static TraceSummaryVO from(ExecutionTrace trace) {
        return TraceSummaryVO.builder()
                .traceId(trace.getTraceId())
                .conversationId(trace.getConversationId())
                .chainId(trace.getChainId())
                .planId(trace.getPlanId())
                .goal(trace.getGoal())
                .status(trace.getStatus())
                .success(trace.getSuccess())
                .errorMessage(trace.getErrorMessage())
                .stepCount(trace.getStepCount())
                .durationMs(trace.getDurationMs())
                .createTime(trace.getCreateTime())
                .build();
    }
}
