package com.example.miniaagent.orchestration.domain;

/**
 * 协作链中的一个阶段（= 一次独立的 Agent 执行）
 *
 * @param index        阶段序号，从 0 开始
 * @param agentId      Agent ID
 * @param agentName    Agent 名称
 * @param traceId      该阶段的执行链路 ID，可单独查询轨迹
 * @param success      该阶段是否成功
 * @param output       该阶段的输出文本（作为下一阶段的输入）
 * @param errorMessage 失败原因
 * @param durationMs   耗时
 */
public record ChainStage(int index,
                         Long agentId,
                         String agentName,
                         String traceId,
                         boolean success,
                         String output,
                         String errorMessage,
                         long durationMs) {
}
