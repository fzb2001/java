package com.example.miniaagent.runtime.pipeline;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;

import java.util.List;

/**
 * Pipeline 接口
 * <p>
 * Pipeline 是 Agent Runtime 中负责执行 ExecutionPlan 的核心模块。
 * 它连接 Planner → ExecutionPlan → Execution → Tool/LLM/Memory。
 * <p>
 * Pipeline 的核心职责：
 * 1. 接收 ExecutionPlan
 * 2. 按 PlanStep 执行任务
 * 3. 管理执行过程（状态更新、异常处理、事件发布）
 * 4. 连接 Action 与 Tool
 * <p>
 * Pipeline 不负责：
 * - 任务规划（属于 Planner）
 * - 工具实现（属于 Tool）
 * - 业务判断（属于 Action）
 * <p>
 * 符合 AP-011: Pipeline 负责执行编排
 * 符合 ADR-001: Pipeline 作为独立执行层
 * 符合 ADR-002: Pipeline 输入必须是 ExecutionPlan
 * 符合 ADR-003: Pipeline 不拥有状态
 * 符合 ADR-005: Pipeline 不直接绑定 Tool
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
     * 执行整个 Pipeline（节点模式）
     *
     * @param agent   Agent 定义
     * @param context Agent 运行时上下文
     * @param result  执行结果
     * @return 执行结果
     */
    RuntimeResult execute(Agent agent, AgentContext context, RuntimeResult result);

    /**
     * 执行 ExecutionPlan（计划模式）
     * <p>
     * 按照 ExecutionPlan 描述的步骤，驱动任务执行。
     * V1 阶段采用 Fail-Fast 策略，执行失败立即停止。
     *
     * @param agent   Agent 定义
     * @param context Agent 运行时上下文
     * @param plan    执行计划
     * @return 执行结果
     */
    RuntimeResult executePlan(Agent agent, AgentContext context, ExecutionPlan plan);
}