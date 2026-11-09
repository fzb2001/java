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
     * 发起人 ID，用于权限校验和个性化
     */
    private String userId;

    /**
     * 调用来源，如 "WEB" / "API" / "CRON"
     */
    private String source;
}