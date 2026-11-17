package com.example.miniaagent.runtime.support;

import com.example.miniaagent.event.DefaultEventBus;
import com.example.miniaagent.planner.support.TestPlans;
import com.example.miniaagent.planner.node.PlannerNode;
import com.example.miniaagent.runtime.core.DefaultAgentRuntime;
import com.example.miniaagent.runtime.core.lifecycle.DefaultRuntimeLifecycle;
import com.example.miniaagent.runtime.executor.AgentExecutor;
import com.example.miniaagent.runtime.pipeline.DefaultPipeline;
import com.example.miniaagent.runtime.pipeline.node.ExecutorNode;
import com.example.miniaagent.tool.DefaultToolRegistry;
import com.example.miniaagent.tool.RuleToolSelector;

import java.util.List;

/**
 * 真实 Runtime 链路装配夹具（测试用，不启动 Spring / 数据库）
 * <p>
 * 组装 PlannerNode + ExecutorNode + DefaultPipeline + DefaultRuntimeLifecycle + DefaultAgentRuntime，
 * ToolRegistry 保持为空，使计划模式在执行首个步骤时触发 Fail-Fast。
 */
public class RealRuntimeFixture {

    public DefaultAgentRuntime runtime() {
        DefaultToolRegistry emptyRegistry = new DefaultToolRegistry();
        RuleToolSelector toolSelector = new RuleToolSelector();
        DefaultEventBus eventBus = new DefaultEventBus();

        // ExecutorNode 只通过该 Pipeline 调用 executePlan()（不遍历节点），
        // 因此这里的节点列表为空不影响真实链路
        DefaultPipeline planExecutor = new DefaultPipeline(List.of(), emptyRegistry, toolSelector, eventBus);
        ExecutorNode executorNode = new ExecutorNode(new AgentExecutor(), planExecutor);
        PlannerNode plannerNode = new PlannerNode(TestPlans.planner(TestPlans.threeStep()));

        DefaultPipeline pipeline = new DefaultPipeline(
                List.of(plannerNode, executorNode), emptyRegistry, toolSelector, eventBus);

        return new DefaultAgentRuntime(new DefaultRuntimeLifecycle(pipeline));
    }
}
