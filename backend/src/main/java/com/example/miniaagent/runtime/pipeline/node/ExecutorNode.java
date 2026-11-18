package com.example.miniaagent.runtime.pipeline.node;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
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
 * 只有一条路径：把 {@link ExecutionPlan} 交给 {@code pipeline.executePlan()} 执行
 * （走 ToolRegistry + inputMapping + outputKey + 事件 + ExecutionHistory）。
 * 计划缺失属于上游契约被破坏，直接失败，不做静默回退——详见 docs/design/pipeline.md。
 * <p>
 * 循环依赖说明：
 * DefaultPipeline 通过 List&lt;PipelineNode&gt; 收集所有节点（含本节点），本节点又需要 Pipeline。
 * 因此使用显式构造器 + 参数级 {@link Lazy}（Lombok 不会把字段注解复制到构造参数，
 * 若把 @Lazy 写在字段上，Spring 构造注入将无法识别，启动时会循环依赖报错）。
 * <p>
 * 符合 AP-011: Pipeline 负责执行编排
 * 符合 AP-013: PlanStep 是最小执行单位
 */
@Slf4j
@Component
@Order(2)
public class ExecutorNode implements PipelineNode {

    private final Pipeline pipeline;

    /**
     * 构造函数
     * <p>
     * 使用显式构造器，并在 Pipeline 参数上标注 {@link Lazy}（懒加载代理），
     * 从而打破 Pipeline 与 PipelineNode 之间的循环依赖。
     *
     * @param pipeline Pipeline（懒加载代理）
     */
    public ExecutorNode(@Lazy Pipeline pipeline) {
        this.pipeline = pipeline;
    }

    @Override
    public RuntimeResult execute(Agent agent, AgentContext context, RuntimeResult result) {
        log.info("========== ExecutorNode Started ==========");

        ExecutionPlan plan = context.getExecutionPlan();
        if (plan == null) {
            // PlannerNode 必定产出计划：无需工具时返回空计划（ADR-009），而不是 null。
            // 计划缺失说明上游契约被破坏，显式失败优于静默跳过——后者会让请求"成功"但什么也没做。
            throw new IllegalStateException("Planner 未产出 ExecutionPlan，ExecutorNode 无法继续");
        }

        log.info("Found ExecutionPlan ({} steps), delegating to pipeline.executePlan()", plan.getStepCount());
        result = pipeline.executePlan(agent, context, plan, result);

        log.info("========== ExecutorNode Finished ==========");
        return result;
    }

    @Override
    public String getName() {
        return "ExecutorNode";
    }
}
