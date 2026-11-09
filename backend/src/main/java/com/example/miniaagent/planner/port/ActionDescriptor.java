package com.example.miniaagent.planner.port;

/**
 * 可执行能力描述
 * <p>
 * Planner 只通过本对象了解"系统能做什么"，不接触 Tool 实例，
 * 从而保持 ADR-004（Planner 不依赖 Tool）的边界。
 *
 * @param action      能力标识，如 QUERY_METRIC
 * @param description 能力说明，供 LLM 理解何时使用
 */
public record ActionDescriptor(String action, String description) {
}
