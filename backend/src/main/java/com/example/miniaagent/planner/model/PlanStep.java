package com.example.miniaagent.planner.model;

import lombok.Data;

import java.util.HashMap;
import java.util.Map;

/**
 * 计划步骤
 * <p>
 * PlanStep 是 ExecutionPlan 中最小的执行单元。
 * Runtime 会按照 PlanStep 顺序完成整个计划。
 * <p>
 * PlanStep 描述需要完成的任务，以及如何获取输入、如何保存输出。
 * 具体如何完成，由 Runtime 决定。
 * <p>
 * 符合 AP-013: PlanStep 是最小执行单位
 * 符合 AP-014: Action 负责能力抽象
 */
@Data
public class PlanStep {

    /**
     * Step唯一标识，用于 Trace、日志、事件使用
     */
    private String stepId;

    /**
     * Step名称，方便阅读、日志输出
     */
    private String name;

    /**
     * 步骤详细任务描述（供 LLM 或人阅读）
     */
    private String description;

    /**
     * 能力标识，如 "QUERY_METRIC"。Pipeline 将用此去 ToolRegistry 查找具体工具
     */
    private String action;

    /**
     * 数据契约，键为 Tool 入参名，值为 RuntimeData 中的 JsonPath（如 "$.cpuResult"）
     */
    private Map<String, String> inputMapping = new HashMap<>();

    /**
     * 结果存储键，Tool 执行后的结果将存入 AgentContext.RuntimeData 的此键名下
     */
    private String outputKey;

    /**
     * 当前Step状态，PENDING、RUNNING、SUCCESS、FAILED、SKIPPED
     */
    private PlanStepStatus status;

    /**
     * 当前Step执行结果，下一步执行可能依赖
     */
    private Object result;

    /**
     * 失败时的错误信息
     */
    private String errorMessage;

    /**
     * 该步骤被重试的次数（Reflection 判定 RETRY / SWITCH_TOOL 时递增）
     * <p>
     * 属于执行期状态，不参与计划契约；写入轨迹时同 {@code execution_step.retry_count}。
     */
    private int retryCount;

    /**
     * 添加输入映射
     *
     * @param paramName 参数名（Tool 需要的参数名）
     * @param jsonPath  在 RuntimeData 中的位置
     * @return PlanStep 实例，支持链式调用
     */
    public PlanStep addInputMapping(String paramName, String jsonPath) {
        if (inputMapping == null) {
            inputMapping = new HashMap<>();
        }
        inputMapping.put(paramName, jsonPath);
        return this;
    }
}