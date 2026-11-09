package com.example.miniaagent.runtime.pipeline.node;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import com.example.miniaagent.runtime.executor.AgentExecutor;
import com.example.miniaagent.runtime.pipeline.Pipeline;
import com.example.miniaagent.runtime.pipeline.PipelineNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Executor 节点
 * <p>
 * Pipeline 中的执行节点，负责执行 Agent 逻辑（@Order(2)，在 PlannerNode 之后执行）。
 * <p>
 * ADR-009（节点模式与计划模式的收敛）：
 * - 当 context 存在 ExecutionPlan 时，委托 {@code pipeline.executePlan()} 执行（标准路径，
 *   走 ToolRegistry + inputMapping + outputKey + 事件 + ExecutionHistory）
 * - 当 context 不存在 ExecutionPlan 时，执行默认逻辑（AgentExecutor）
 * <p>
 * 循环依赖说明：
 * DefaultPipeline 通过 List&lt;PipelineNode&gt; 收集所有节点（含本节点），本节点又需要 Pipeline。
 * 因此使用显式构造器 + 参数级 {@link Lazy}（Lombok 不会把字段注解复制到构造参数，
 * 若把 @Lazy 写在字段上，Spring 构造注入将无法识别，启动时会循环依赖报错）。
 * <p>
 * 符合 AP-007: 一个 Node 只负责一种能力
 * 符合 AP-008: Node 之间禁止直接调用
 * 符合 AP-009: Node 可插拔
 * 符合 ADR-009: 节点模式与计划模式的收敛
 */
@Slf4j
@Component
@Order(2)
public class ExecutorNode implements PipelineNode {

    private final AgentExecutor agentExecutor;
    private final Pipeline pipeline;

    /**
     * 构造函数
     * <p>
     * 使用显式构造器，并在 Pipeline 参数上标注 {@link Lazy}（懒加载代理），
     * 从而打破 Pipeline 与 PipelineNode 之间的循环依赖。
     *
     * @param agentExecutor Agent 执行器
     * @param pipeline      Pipeline（懒加载代理）
     */
    public ExecutorNode(AgentExecutor agentExecutor, @Lazy Pipeline pipeline) {
        this.agentExecutor = agentExecutor;
        this.pipeline = pipeline;
    }

    @Override
    public RuntimeResult execute(Agent agent, AgentContext context, RuntimeResult result) {
        log.info("========== ExecutorNode Started ==========");

        ExecutionPlan plan = context.getExecutionPlan();

        if (plan != null) {
            // ADR-009 推荐路径：有 ExecutionPlan 时委托 pipeline.executePlan()
            log.info("Found ExecutionPlan ({} steps), delegating to pipeline.executePlan()", plan.getStepCount());
            result = pipeline.executePlan(agent, context, plan, result);
        } else {
            log.info("No ExecutionPlan found, executing default logic via AgentExecutor");
            result = agentExecutor.execute(agent, context, result);
        }

        log.info("========== ExecutorNode Finished ==========");
        return result;
    }

    @Override
    public String getName() {
        return "ExecutorNode";
    }
}
