/**
 * Orchestration（多 Agent 编排）模块
 * <p>
 * PRD M4 的最小闭环：多个 Agent 串行执行，前一个的输出作为后一个的输入，
 * 每个 Agent 持有独立的 AgentContext，链上各条 trace 通过 chainId 串联。
 * <p>
 * 明确不做：DAG 编排、并行调度、Agent 间协商。
 */
package com.example.miniaagent.orchestration;
