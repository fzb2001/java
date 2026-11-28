package com.example.miniaagent.llm;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 模型请求的一次工具调用
 * <p>
 * 与 OpenAI Chat Completions 的 {@code message.tool_calls[i]} 一一对应：
 * {@code id} 用来把「调用」与「结果消息」配对，{@code arguments} 保留模型给出的原始 JSON 字符串，
 * <b>不在这一层解析</b>——解析与容错属于调用方（循环执行器）的职责，
 * 让参数格式问题能以「工具报错」的形式回灌给模型，而不是抛异常打断整条执行。
 * <p>
 * 为什么不复用 {@code planner.model.PlanStep}：那是「计划模式」的静态步骤，
 * 有 status / inputMapping / outputKey 等执行期字段；本对象只表示模型的一次意图，
 * 两者混用会让循环模式被迫承担计划模式的全部语义（AP-033：Action 与 Tool 分离的同理）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LlmToolCall {

    /**
     * 调用 ID，回填工具结果时必须原样带回
     */
    private String id;

    /**
     * 工具名（本系统即 action 标识，如 QUERY_METRIC）
     */
    private String name;

    /**
     * 参数 JSON 字符串，如 {"serverId":"server-003"}
     */
    private String arguments;
}
