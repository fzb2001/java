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
 * 符合 AP-007: Pipeline 不拥有状态（状态在 AgentContext 与 ExecutionPlan）
 * 符合 AP-016: ExecutionPlan 不绑定 Tool
 * 符合 ADR-002: Pipeline 执行模型（输入是 ExecutionPlan 或节点链）
 */
public interface Pipeline {

    /**
     * 获取所有节点列表
     *
     * @return 不可变的节点列表副本，调用方无法反向修改 Pipeline 内部状态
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
     * <p>
     * 传入的 result 由调用方持有，Pipeline 只允许 mutate、不允许 replace，
     * 以保证上游写入的 agentId / conversationId / traceId 等字段不会丢失。
     *
     * @param agent   Agent 定义
     * @param context Agent 运行时上下文
     * @param plan    执行计划
     * @param result  上游传入的执行结果
     * @return 执行结果（与入参为同一实例）
     */
    RuntimeResult executePlan(Agent agent, AgentContext context, ExecutionPlan plan, RuntimeResult result);
}