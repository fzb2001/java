package com.example.miniaagent.agent.domain;

/**
 * 一轮对话历史
 * <p>
 * 执行期间只读的历史快照，由 MemoryLoadNode 从会话存储中加载并放入 AgentContext，
 * 供 Planner 组装提示词使用。
 * <p>
 * 放在 agent.domain 而不是 memory 模块，是为了让 Planner 只依赖上下文，
 * 不反向依赖 Memory 模块（保持单向依赖）。
 *
 * @param role    角色：user / assistant / system
 * @param content 消息内容
 */
public record ConversationTurn(String role, String content) {
}
