package com.example.miniaagent.runtime.pipeline;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.agent.domain.ExecutionHistory;
import com.example.miniaagent.event.DefaultEventBus;
import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.model.PlanStatus;
import com.example.miniaagent.planner.model.PlanStep;
import com.example.miniaagent.planner.model.PlanStepStatus;
import com.example.miniaagent.reflection.core.ReflectionPort;
import com.example.miniaagent.reflection.core.ReflectionVerdict;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import com.example.miniaagent.tool.DefaultToolRegistry;
import com.example.miniaagent.tool.RuleToolSelector;
import com.example.miniaagent.tool.Tool;
import com.example.miniaagent.tool.model.Capability;
import com.example.miniaagent.tool.model.CapabilityMetadata;
import com.example.miniaagent.tool.model.ToolMetadata;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pipeline 与 Reflection 的协作
 * <p>
 * 四个契约：
 * 1. RETRY 会真的重跑同一步，且不影响计划正常收尾
 * 2. ABORT 等价于改造前的 Fail-Fast，不产生额外调用
 * 3. 重试次数有上界（整条执行 1 次），工具一直失败不会打转
 * 4. SWITCH_TOOL 会排除已失败的实现，选中能力域内的另一个工具
 */
class ReflectionPipelineTest {

    private AgentContext context;
    private Agent agent;

    @BeforeEach
    void setUp() {
        context = new AgentContext();
        context.setTraceId("trace-1");
        context.setConversationId("conv-1");
        context.setUserInput("测试反射重试");

        agent = new Agent();
        agent.setId(1L);
        agent.setName("测试 Agent");
    }

    @Test
    void retry_thenSucceeds() {
        ProbeTool tool = new ProbeTool("tool-a", 1);
        DefaultPipeline pipeline = pipelineWith(tool, (request, ctx) -> ReflectionVerdict.retry("连接超时，先重试"));
        ExecutionPlan plan = singleStepPlan();

        RuntimeResult result = pipeline.executePlan(agent, context, plan, new RuntimeResult());

        assertTrue(result.getSuccess(), "重试成功后整条执行应为成功");
        assertEquals(PlanStatus.FINISHED, plan.getStatus());
        assertEquals(PlanStepStatus.SUCCESS, plan.getSteps().get(0).getStatus());
        assertEquals(2, tool.calls, "失败一次 + 重试一次");
        assertEquals(1, plan.getSteps().get(0).getRetryCount());

        ExecutionHistory history = context.getExecutionHistory();
        assertEquals(2, history.size(), "失败尝试与成功尝试都要留痕");
        assertFalse(history.getEntries().get(0).isSuccess());
        assertTrue(history.getEntries().get(0).getReflection().startsWith("RETRY"));
        assertEquals(1, history.getEntries().get(0).getRetryCount());
        assertTrue(history.getEntries().get(1).isSuccess());
    }

    @Test
    void abort_doesNotRetry() {
        ProbeTool tool = new ProbeTool("tool-a", Integer.MAX_VALUE);
        DefaultPipeline pipeline = pipelineWith(tool, (request, ctx) -> ReflectionVerdict.abort("参数非法"));
        ExecutionPlan plan = singleStepPlan();

        RuntimeResult result = pipeline.executePlan(agent, context, plan, new RuntimeResult());

        assertFalse(result.getSuccess());
        assertEquals(PlanStatus.FAILED, plan.getStatus());
        assertEquals(1, tool.calls, "放弃时不应再调用工具");
        assertEquals(1, context.getExecutionHistory().size());
        assertTrue(context.getExecutionHistory().getEntries().get(0).getReflection().startsWith("ABORT"));
    }

    /**
     * 工具永远失败 + 反思永远建议重试：必须只重试一次，不能打转
     */
    @Test
    void retryBudget_isOnePerExecution() {
        ProbeTool tool = new ProbeTool("tool-a", Integer.MAX_VALUE);
        DefaultPipeline pipeline = pipelineWith(tool, (request, ctx) -> ReflectionVerdict.retry("再试试"));
        ExecutionPlan plan = singleStepPlan();

        RuntimeResult result = pipeline.executePlan(agent, context, plan, new RuntimeResult());

        assertFalse(result.getSuccess());
        assertEquals(2, tool.calls, "首次 + 1 次重试，之后必须放弃");
        assertEquals(2, context.getExecutionHistory().size());
        assertEquals(PlanStatus.FAILED, plan.getStatus());
    }

    @Test
    void switchTool_usesAlternative() {
        ProbeTool flaky = new ProbeTool("tool-a", Integer.MAX_VALUE);
        ProbeTool healthy = new ProbeTool("tool-b", 0);
        DefaultPipeline pipeline = pipelineWith(List.of(flaky, healthy), (request, ctx) -> {
            if ("tool-a".equals(request.toolId()) && !request.alternativeToolIds().isEmpty()) {
                return ReflectionVerdict.switchTool("当前实现不可用", request.alternativeToolIds().get(0));
            }
            return ReflectionVerdict.abort("没有别的办法");
        });
        ExecutionPlan plan = singleStepPlan();

        RuntimeResult result = pipeline.executePlan(agent, context, plan, new RuntimeResult());

        assertTrue(result.getSuccess(), "换工具后应成功");
        assertEquals(1, flaky.calls);
        assertEquals(1, healthy.calls, "第二个工具应被选中执行");
        assertEquals(2, context.getExecutionHistory().size());
    }

    /**
     * 反思实现自己抛异常时，执行链只能当「放弃」处理，绝不能继续重试
     */
    @Test
    void reflectionThrows_isTreatedAsAbort() {
        ProbeTool tool = new ProbeTool("tool-a", Integer.MAX_VALUE);
        ReflectionPort broken = (request, ctx) -> {
            throw new IllegalStateException("reflection down");
        };
        DefaultPipeline pipeline = pipelineWith(tool, broken);
        ExecutionPlan plan = singleStepPlan();

        RuntimeResult result = pipeline.executePlan(agent, context, plan, new RuntimeResult());

        assertFalse(result.getSuccess());
        assertEquals(1, tool.calls);
        ExecutionHistory.HistoryEntry entry = context.getExecutionHistory().getEntries().get(0);
        assertNotNull(entry.getReflection());
        assertTrue(entry.getReflection().startsWith("ABORT"));
    }

    private DefaultPipeline pipelineWith(Tool tool, ReflectionPort reflection) {
        return pipelineWith(List.of(tool), reflection);
    }

    private DefaultPipeline pipelineWith(List<Tool> tools, ReflectionPort reflection) {
        DefaultToolRegistry registry = new DefaultToolRegistry();
        Capability capability = new Capability();
        capability.setMetadata(CapabilityMetadata.builder()
                .capabilityId("test-capability")
                .name("测试能力")
                .description("仅用于测试的工具集合")
                .type("TEST")
                .build());
        tools.forEach(capability::addTool);
        registry.registerCapability(capability);

        return new DefaultPipeline(List.of(), registry, new RuleToolSelector(),
                new DefaultEventBus(), reflection);
    }

    private ExecutionPlan singleStepPlan() {
        PlanStep step = new PlanStep();
        step.setStepId("s1");
        step.setName("查询指标");
        step.setAction("TEST_ACTION");
        step.setOutputKey("out");

        ExecutionPlan plan = new ExecutionPlan();
        plan.setPlanId("plan-1");
        plan.setGoal("测试反思重试");
        plan.addStep(step);
        return plan;
    }

    /**
     * 可控工具：前 N 次调用抛错，之后成功
     */
    private static class ProbeTool implements Tool {

        private final String toolId;
        private final int failuresBeforeSuccess;
        private int calls;

        private ProbeTool(String toolId, int failuresBeforeSuccess) {
            this.toolId = toolId;
            this.failuresBeforeSuccess = failuresBeforeSuccess;
        }

        @Override
        public String getAction() {
            return "TEST_ACTION";
        }

        @Override
        public ToolMetadata getMetadata() {
            return ToolMetadata.builder()
                    .toolId(toolId)
                    .name(toolId)
                    .type("TEST")
                    .description("测试工具 " + toolId)
                    .build();
        }

        @Override
        public Object execute(Map<String, Object> input) {
            calls++;
            if (calls <= failuresBeforeSuccess) {
                throw new RuntimeException("boom-" + calls);
            }
            return toolId + "-ok";
        }
    }
}
