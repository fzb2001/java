package com.example.miniaagent.orchestration.api.vo;

import com.example.miniaagent.orchestration.domain.ChainResult;
import com.example.miniaagent.orchestration.domain.ChainStage;
import lombok.Builder;
import lombok.Data;

import java.util.List;

/**
 * 串行协作结果 VO
 */
@Data
@Builder
public class ChainResultVO {

    private String chainId;
    private boolean success;
    private String errorMessage;
    private long durationMs;
    private List<StageVO> stages;

    public static ChainResultVO from(ChainResult result) {
        return ChainResultVO.builder()
                .chainId(result.chainId())
                .success(result.success())
                .errorMessage(result.errorMessage())
                .durationMs(result.durationMs())
                .stages(result.stages().stream().map(StageVO::from).toList())
                .build();
    }

    /**
     * 单个阶段
     */
    @Data
    @Builder
    public static class StageVO {

        private int index;
        private Long agentId;
        private String agentName;
        private String traceId;
        private boolean success;
        private String output;
        private String errorMessage;
        private long durationMs;

        public static StageVO from(ChainStage stage) {
            return StageVO.builder()
                    .index(stage.index())
                    .agentId(stage.agentId())
                    .agentName(stage.agentName())
                    .traceId(stage.traceId())
                    .success(stage.success())
                    .output(stage.output())
                    .errorMessage(stage.errorMessage())
                    .durationMs(stage.durationMs())
                    .build();
        }
    }
}
