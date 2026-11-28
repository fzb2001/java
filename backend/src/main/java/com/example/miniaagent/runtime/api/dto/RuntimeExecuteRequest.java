package com.example.miniaagent.runtime.api.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.Map;

/**
 * Runtime 执行请求 DTO
 * <p>
 * 封装执行 Agent 的请求参数。
 */
@Data
public class RuntimeExecuteRequest {

    /**
     * 要执行的 Agent ID
     */
    @NotNull(message = "agentId 不能为空")
    private Long agentId;

    /**
     * 会话 ID
     */
    private String conversationId;

    /**
     * 用户输入内容
     */
    private String userInput;

    /**
     * 变量映射
     */
    private Map<String, Object> variables;

    /**
     * 调用来源，如 "WEB" / "API" / "CRON"
     * <p>
     * 这里刻意没有 {@code userId}：发起人只能来自令牌。
     * 一旦允许请求体指定，任何人都能伪造他人身份落库，归属隔离形同虚设。
     */
    private String source;
}