package com.example.miniaagent.orchestration.api.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.List;

/**
 * 串行协作请求
 */
@Data
public class ChainExecuteRequest {

    /**
     * 参与协作的 Agent ID，按执行顺序
     * <p>
     * 为空时取库中前两个，便于演示直接跑通。
     */
    private List<Long> agentIds;

    /**
     * 会话 ID；为空时用 chainId 兜底
     */
    private String conversationId;

    /**
     * 用户原始请求
     */
    @NotBlank(message = "userInput 不能为空")
    private String userInput;

    /**
     * 发起人
     */
    private String userId;
}
