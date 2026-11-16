package com.example.miniaagent.runtime.pipeline;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.event.DefaultEventBus;
import com.example.miniaagent.llm.LlmClient;
import com.example.miniaagent.llm.LlmProperties;
import com.example.miniaagent.llm.LlmRequest;
import com.example.miniaagent.llm.LlmResponse;
import com.example.miniaagent.planner.core.Planner;
import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.model.PlanStatus;
import com.example.miniaagent.planner.node.PlannerNode;
import com.example.miniaagent.runtime.api.stream.RuntimeStreamRunner;
import com.example.miniaagent.runtime.api.stream.StreamSink;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import com.example.miniaagent.runtime.core.DefaultAgentRuntime;
import com.example.miniaagent.runtime.core.lifecycle.DefaultRuntimeLifecycle;
import com.example.miniaagent.runtime.executor.AgentExecutor;
import com.example.miniaagent.runtime.pipeline.node.ExecutorNode;
import com.example.miniaagent.runtime.pipeline.node.ResponderNode;
import com.example.miniaagent.tool.DefaultToolRegistry;
import com.example.miniaagent.tool.RuleToolSelector;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 空计划端到端测试（手工装配，不启动 Spring / 不连数据库）
 * <p>
 * 固定的是「Planner 判定不需要工具之后，整条链路仍然能产出一个回答」：
 * 0 步 → pipeline 正常结束（data 为 null）→ 作答节点用通用知识补齐 → 统计为 0 次工具调用。
 * 这条路径以前是断的：作答节点看到「无步骤」直接 return，用户什么都拿不到。
 */
class EmptyPlanPipelineTest {

    private static final String ANSWER = "本次未查询实时监控数据，以下为通用说明与建议。";

    @Test
    void emptyPlan_stillProducesAnswerAndZeroToolCalls() {
        DefaultAgentRuntime runtime = runtime(new FakeLlmClient(ANSWER, "stop"));

        AgentContext context = context();
        RuntimeResult result = runtime.execute(agent(), context);

        assertTrue(Boolean.TRUE.equals(result.getSuccess()), "空计划不应被判成失败");
        assertEquals(PlanStatus.FINISHED, result.getPlan().getStatus());
        assertEquals(0, result.getPlan().getStepCount());
        assertEquals(ANSWER, result.getData(), "回答来自模型，而不是工具输出");
        assertEquals(0, result.getToolCalls(), "没有调用任何工具");
    }

    @Test
    void emptyPlan_streamRunner_emitsDoneWithoutAnswerEmpty() {
        DefaultAgentRuntime runtime = runtime(new FakeLlmClient(ANSWER, "stop"));
        RecordingSink sink = new RecordingSink();
        RuntimeStreamRunner runner = new RuntimeStreamRunner(runtime, new ObjectMapper());

        runner.run(agent(), context(), sink);

        assertEquals(List.of("done"), sink.names, "有回答就必须发 done，不能误判成 ANSWER_EMPTY");
        assertEquals(ANSWER, sink.payload("done").get("data"));
        assertEquals(0, sink.payload("done").get("toolCalls"));
        assertTrue(sink.completed, "无论成败都要关连接");
    }

    @Test
    void emptyPlan_modelReturnsNothing_reportsAnswerEmpty() {
        // 模型什么都没给：宁可报「回答生成失败」，也不能退回报告模板
        DefaultAgentRuntime runtime = runtime(new FakeLlmClient("   ", "stop"));
        RecordingSink sink = new RecordingSink();
        RuntimeStreamRunner runner = new RuntimeStreamRunner(runtime, new ObjectMapper());

        runner.run(agent(), context(), sink);

        assertEquals("ANSWER_EMPTY", sink.payload("error").get("code"));
        assertFalse(sink.names.contains("done"));
    }

    // ================= 装配辅助 =================

    /**
     * 只装 Planner → Executor → Responder 三个节点；空计划本来就用不到工具，
     * 因此 ToolRegistry 留空，也顺便证明「空计划不会碰 Registry」
     */
    private DefaultAgentRuntime runtime(LlmClient llmClient) {
        DefaultToolRegistry registry = new DefaultToolRegistry();
        RuleToolSelector selector = new RuleToolSelector();
        DefaultEventBus eventBus = new DefaultEventBus();

        DefaultPipeline planExecutor = new DefaultPipeline(List.of(), registry, selector, eventBus);
        ExecutorNode executorNode = new ExecutorNode(new AgentExecutor(), planExecutor);
        PlannerNode plannerNode = new PlannerNode(new EmptyPlanner());
        ResponderNode responderNode = new ResponderNode(llmClient, properties(), new ObjectMapper());

        DefaultPipeline pipeline = new DefaultPipeline(
                List.of(plannerNode, executorNode, responderNode), registry, selector, eventBus);
        return new DefaultAgentRuntime(new DefaultRuntimeLifecycle(pipeline));
    }

    /**
     * 固定返回空计划的规划器
     */
    private class EmptyPlanner implements Planner {

        @Override
        public ExecutionPlan generatePlan(Agent agent, AgentContext context) {
            return emptyPlan();
        }

        @Override
        public String getName() {
            return "EmptyPlanner";
        }
    }

    private ExecutionPlan emptyPlan() {
        ExecutionPlan plan = new ExecutionPlan();
        plan.setPlanId("plan-empty");
        plan.setName("直接回答");
        plan.setGoal("回答用户问题，无需查询服务器数据");
        plan.setSteps(new ArrayList<>());
        plan.setStatus(PlanStatus.CREATED);
        plan.setCurrentStep(0);
        return plan;
    }

    private LlmProperties properties() {
        LlmProperties properties = new LlmProperties();
        properties.setEnabled(true);
        properties.setAnswerEnabled(true);
        properties.setBaseUrl("http://localhost:11434/v1");
        properties.setModel("test-model");
        return properties;
    }

    private Agent agent() {
        Agent agent = new Agent();
        agent.setId(1L);
        agent.setName("测试 Agent");
        return agent;
    }

    private AgentContext context() {
        AgentContext context = new AgentContext();
        context.setUserInput("你好");
        context.setTraceId("trace-empty");
        context.setAgentId(1L);
        return context;
    }

    /**
     * 固定返回一条回答的假客户端
     */
    private static class FakeLlmClient implements LlmClient {

        private final String content;
        private final String finishReason;

        private FakeLlmClient(String content, String finishReason) {
            this.content = content;
            this.finishReason = finishReason;
        }

        @Override
        public LlmResponse chat(LlmRequest request) {
            return LlmResponse.builder()
                    .content(content)
                    .model("fake-model")
                    .finishReason(finishReason)
                    .build();
        }
    }

    /**
     * 记录事件的假 sink（streamsAnswer 默认 false，走阻塞作答路径）
     */
    private static class RecordingSink implements StreamSink {

        private final List<String> names = new ArrayList<>();
        private final Map<String, Object> payloads = new LinkedHashMap<>();
        private boolean completed;

        @Override
        public void event(String name, Object payload) {
            names.add(name);
            payloads.put(name, payload);
        }

        @Override
        public boolean isOpen() {
            return !completed;
        }

        @Override
        public void complete() {
            completed = true;
        }

        @SuppressWarnings("unchecked")
        private Map<String, Object> payload(String name) {
            return (Map<String, Object>) payloads.get(name);
        }
    }
}
