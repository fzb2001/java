package com.example.miniaagent.runtime.api.vo;

import com.example.miniaagent.planner.model.ExecutionPlan;
import lombok.Data;

/**
 * Runtime 执行结果 VO（View Object）
 * <p>
 * 封装 Agent 执行后的返回结果，用于 HTTP 接口返回。
 * <p>
 * 设计为可扩展结构，后续可增加：
 * - Trace（链路追踪）
 * - TokenUsage（Token 使用量）
 * - ToolCall（工具调用记录）
 * - Response（LLM 响应）
 */
@Data
public class RuntimeResult {

    /**
     * 执行是否成功
     */
    private Boolean success;

    /**
     * 执行结果消息
     */
    private String message;

    /**
     * 执行开始时间戳（毫秒）
     */
    private Long startTime;

    /**
     * 执行结束时间戳（毫秒）
     */
    private Long endTime;

    /**
     * 执行耗时（毫秒）
     */
    private Long duration;

    /**
     * 执行的 Agent ID
     */
    private Long agentId;

    /**
     * 会话 ID
     */
    private String conversationId;

    /**
     * 执行结果数据
     */
    private Object data;

    /**
     * 错误信息（执行失败时）
     */
    private String errorMessage;

    /**
     * 追踪 ID（预留，后续扩展）
     */
    private String traceId;

    /**
     * Token 使用量（预留，后续扩展）
     */
    private Long tokenUsage;

    /**
     * 工具调用次数（预留，后续扩展）
     */
    private Integer toolCalls;

    /**
     * 模型名称（预留，后续扩展）
     */
    private String modelName;

    /**
     * 执行计划（由 Planner 生成）
     */
    private ExecutionPlan plan;
}