package com.example.miniaagent.trace.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 执行步骤轨迹（一个步骤一行）
 * <p>
 * 字段来源是 {@code ExecutionHistory.HistoryEntry}，额外补了 stepIndex 与
 * Reflection 预留列（reflection / retryCount），使 M3 不需要再改表。
 */
@Data
@TableName("execution_step")
public class ExecutionStep {

    /**
     * 自增主键
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属执行链路 ID
     */
    @TableField("trace_id")
    private String traceId;

    /**
     * 步骤下标，从 0 开始，用于排序
     */
    @TableField("step_index")
    private Integer stepIndex;

    /**
     * PlanStep ID
     */
    @TableField("step_id")
    private String stepId;

    /**
     * 步骤名称
     */
    @TableField("name")
    private String name;

    /**
     * 能力标识（如 QUERY_METRIC）
     */
    @TableField("action")
    private String action;

    /**
     * 实际执行的工具名
     */
    @TableField("tool_name")
    private String toolName;

    /**
     * 为什么选这个工具
     */
    @TableField("selection_reason")
    private String selectionReason;

    /**
     * 选择来源：single / rule / llm / fallback
     */
    @TableField("selection_source")
    private String selectionSource;

    /**
     * 工具入参 JSON（超长截断）
     */
    @TableField("input_json")
    private String inputJson;

    /**
     * 工具出参 JSON（超长截断）
     */
    @TableField("output_json")
    private String outputJson;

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
     * 耗时（毫秒）
     */
    @TableField("duration_ms")
    private Long durationMs;

    /**
     * M3 预留：反思结论（如 RETRY / SWITCH_TOOL / ABORT + 理由）
     */
    @TableField("reflection")
    private String reflection;

    /**
     * M3 预留：该步骤被重试的次数
     */
    @TableField("retry_count")
    private Integer retryCount;

    /**
     * 创建时间
     */
    @TableField("create_time")
    private LocalDateTime createTime;
}
