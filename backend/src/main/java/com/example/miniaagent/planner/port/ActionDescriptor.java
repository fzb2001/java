package com.example.miniaagent.planner.port;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 可执行能力描述
 * <p>
 * Planner 只通过本对象了解"系统能做什么"，不接触 Tool 实例，
 * 从而保持 ADR-004（Planner 不依赖 Tool）的边界。
 * <p>
 * 除能力说明外，还携带该能力的参数契约（由 Tool 元数据汇总而来）：
 * LLM 规划时据此生成合法的 inputMapping，解析阶段据此校验参数名，
 * 避免"计划能跑但结果错误"（模型猜参数名 → 工具拿到 null）。
 *
 * @param action       能力标识，如 QUERY_METRIC
 * @param description  能力说明，供 LLM 理解何时使用
 * @param inputParams  输入参数（参数名 → 说明）；同一 action 多个实现取并集
 * @param outputFields 输出字段（字段名 → 说明）；同一 action 多个实现取并集
 */
public record ActionDescriptor(String action,
                               String description,
                               Map<String, String> inputParams,
                               Map<String, String> outputFields) {

    /**
     * 兼容无契约场景（能力未声明参数结构时）
     */
    public ActionDescriptor(String action, String description) {
        this(action, description, Map.of(), Map.of());
    }

    public ActionDescriptor {
        // 保留插入顺序：注册顺序决定提示词里参数的展示顺序，保证可复现
        inputParams = inputParams == null || inputParams.isEmpty()
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(inputParams));
        outputFields = outputFields == null || outputFields.isEmpty()
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(outputFields));
    }

    /**
     * 是否声明了输入契约；未声明时跳过参数名校验，避免误伤
     */
    public boolean hasInputContract() {
        return !inputParams.isEmpty();
    }
}
