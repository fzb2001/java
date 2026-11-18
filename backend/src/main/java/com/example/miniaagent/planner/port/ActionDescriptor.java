package com.example.miniaagent.planner.port;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 可执行能力描述
 * <p>
 * Planner 只通过本对象了解"系统能做什么"，不接触 Tool 实例，
 * 从而保持「Planner 不接触 Tool 实例」的边界（见 docs/design/planner.md）。
 * <p>
 * 除能力说明外，还携带该能力的参数契约（由 Tool 元数据汇总而来）：
 * LLM 规划时据此生成合法的 inputMapping，解析阶段据此校验参数名与取值形态，
 * 避免"计划能跑但结果错误"（模型猜参数名 → 工具拿到 null）。
 * <p>
 * <b>输出信息为什么只留字段名</b>：{@code inputMapping} 的 {@code $.xxx} 指向
 * 步骤级 {@code outputKey}，而 {@code RuntimeData.getByPath} 直接按 key 查 Map、
 * 不支持 {@code $.serverMetrics.cpu} 这类下钻，下游 Tool 也接收整个对象而非按字段取。
 * 因此字段说明对编排没有价值，留着只会把提示词撑长；模型只需要知道
 * 「这一步能拿到哪些数据」来决定要不要往下走。
 *
 * @param action       能力标识，如 QUERY_METRIC
 * @param description   一句话说明「做什么」
 * @param whenToUse     何时该用（语义条件，不是关键词）
 * @param whenNotToUse  何时不该用，用于区分同类能力
 * @param inputParams   输入参数的完整契约
 * @param provides      产出的字段名列表
 */
public record ActionDescriptor(String action,
                               String description,
                               String whenToUse,
                               String whenNotToUse,
                               Map<String, ToolParameter> inputParams,
                               List<String> provides) {

    public ActionDescriptor {
        // 保留插入顺序：注册顺序决定提示词里参数的展示顺序，保证可复现
        inputParams = inputParams == null || inputParams.isEmpty()
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(inputParams));
        provides = provides == null || provides.isEmpty()
                ? List.of()
                : List.copyOf(provides);
    }

    /**
     * 兼容无契约场景（能力未声明参数结构时）
     */
    public ActionDescriptor(String action, String description) {
        this(action, description, null, null, Map.of(), List.of());
    }

    /**
     * 旧契约构造：从「参数名 → 中文说明」的扁平 Map 建 descriptor
     * <p>
     * 仅用于测试与兼容路径。参数会按 {@link ToolParameter#parse} 归一化，
     * 与生产路径走同一套解析逻辑。
     */
    public static ActionDescriptor legacy(String action,
                                          String description,
                                          Map<String, String> inputParams,
                                          Map<String, String> outputFields) {
        Map<String, ToolParameter> params = new LinkedHashMap<>();
        if (inputParams != null) {
            inputParams.forEach((name, text) -> params.put(name, ToolParameter.parse(name, text)));
        }
        List<String> provides = outputFields == null
                ? List.of()
                : List.copyOf(outputFields.keySet());
        return new ActionDescriptor(action, description, null, null, params, provides);
    }

    /**
     * 是否声明了输入契约；未声明时跳过参数名校验，避免误伤
     */
    public boolean hasInputContract() {
        return !inputParams.isEmpty();
    }
}
