package com.example.miniaagent.runtime.pipeline;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;

import java.util.List;

/**
 * Pipeline 接口
 * <p>
 * 负责维护整个执行链，按照顺序执行所有节点。
 * Pipeline 不关心每个 Node 做什么，只负责组织执行顺序。
 * <p>
 * 未来架构演进：
 * Pipeline 将越来越轻，执行逻辑委托给 NodeExecutor，
 * 由 NodeExecutor 统一处理：before、after、retry、timeout、exception、metric。
 */
public interface Pipeline {

    /**
     * 添加节点到 Pipeline
     *
     * @param node 要添加的节点
     * @return Pipeline 实例，支持链式调用
     */
    Pipeline addNode(PipelineNode node);

    /**
     * 获取所有节点列表
     *
     * @return 节点列表
     */
    List<PipelineNode> getNodes();

    /**
     * 执行整个 Pipeline
     *
     * @param agent   Agent 定义
     * @param context Agent 运行时上下文
     * @param result  执行结果
     * @return 执行结果
     */
    RuntimeResult execute(Agent agent, AgentContext context, RuntimeResult result);
}