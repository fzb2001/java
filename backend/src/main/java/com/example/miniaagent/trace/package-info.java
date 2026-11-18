/**
 * Trace（链路追踪）模块
 * <p>
 * V2 · M2：把请求级的 ExecutionHistory 落成 execution_trace / execution_step 两张表，
 * 提供按 traceId 与 conversationId 的查询接口。
 * <p>
 * 写入点在 DefaultAgentRuntime 收口（不是 Pipeline 节点）：token 与模型名是在 Pipeline
 * 跑完之后才回填到 RuntimeResult 的，节点落库会永远写入 null 统计。
 */
package com.example.miniaagent.trace;