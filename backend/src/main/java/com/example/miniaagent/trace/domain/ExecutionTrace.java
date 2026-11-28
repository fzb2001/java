package com.example.miniaagent.trace.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 执行轨迹（一次执行一行）
 * <p>
 * 是 {@code ExecutionHistory} 的持久化快照：请求结束后内存对象销毁，
 * 这里保留「这一次到底发生了什么」，供排查与 Reflection 使用。
 * <p>
 * 与 {@link ExecutionStep} 是一对多关系，按 traceId 关联。
 */
@Data
@TableName("execution_trace")
public class ExecutionTrace {

    /**
     * 执行链路 ID（主键，由 Runtime 生成，不自动递增）
     */
    @TableId(value = "trace_id", type = IdType.INPUT)
    private String traceId;

    /**
     * 会话 ID
     */
    @TableField("conversation_id")
    private String conversationId;

    /**
     * 协作链 ID
     * <p>
     * 多个 Agent 串行协作时共享同一个值，用于把各自的 trace 串成一条链；
     * 单 Agent 执行为 null。
     */
    @TableField("chain_id")
    private String chainId;

    /**
     * 发起人用户 ID
     * <p>
     * 存字符串而不是 BIGINT：会话表的 user_id 就是 VARCHAR，
     * 两处保持一致，查询时可以直接 join 或比较，不需要来回转换。
     */
    @TableField("user_id")
    private String userId;

    /**
     * Agent ID
     */
    @TableField("agent_id")
    private Long agentId;

    /**
     * 本轮用户输入
     */
    @TableField("user_input")
    private String userInput;

    /**
     * 计划 ID
     */
    @TableField("plan_id")
    private String planId;

    /**
     * 计划目标
     */
    @TableField("goal")
    private String goal;

    /**
     * 计划状态（PlanStatus 枚举的 code）
     */
    @TableField("status")
    private String status;

    /**
     * 是否成功
     */
    @TableField("success")
    private Boolean success;

    /**
     * 失败原因
     */
    @TableField("error_message")
    private String errorMessage;

    /**
     * 步骤数（等于 execution_step 的行数）
     */
    @TableField("step_count")
    private Integer stepCount;

    /**
     * 总耗时（毫秒）
     */
    @TableField("duration_ms")
    private Long durationMs;

    /**
     * 最后一次调用的模型名
     */
    @TableField("model_name")
    private String modelName;

    /**
     * 提示词 token；端点不返回 usage 时为 null（不伪造 0）
     */
    @TableField("prompt_tokens")
    private Integer promptTokens;

    /**
     * 生成 token；端点不返回 usage 时为 null
     */
    @TableField("completion_tokens")
    private Integer completionTokens;

    /**
     * 创建时间
     */
    @TableField("create_time")
    private LocalDateTime createTime;
}
