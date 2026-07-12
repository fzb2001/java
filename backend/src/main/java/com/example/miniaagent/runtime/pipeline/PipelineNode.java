package com.example.miniaagent.runtime.pipeline;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;

/**
 * Pipeline 节点接口
 * <p>
 * 表示 Pipeline 中的一个执行节点。
 * 所有能力模块（Planner、Memory、Tool、LLM、Reflection等）都应该实现此接口。
 * Node 之间完全解耦，只通过 AgentContext 共享数据。
 * <p>
 * 未来执行方式：
 * 不会直接调用 node.execute(context)，
 * 而是通过 NodeExecutor.execute(node, context)，
 * 由 NodeExecutor 统一处理：before、after、retry、timeout、exception、metric。
 */
public interface PipelineNode {

    /**
     * 执行节点逻辑
     *
     * @param agent   Agent 定义
     * @param context Agent 运行时上下文，所有 Node 共享的数据中心
     * @param result  执行结果
     * @return 执行结果
     */
    RuntimeResult execute(Agent agent, AgentContext context, RuntimeResult result);

    /**
     * 获取节点名称
     *
     * @return 节点名称
     */
    String getName();
}