package com.example.miniaagent.runtime.core.lifecycle;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.common.enums.State;
import com.example.miniaagent.event.DefaultEventBus;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import com.example.miniaagent.runtime.pipeline.DefaultPipeline;
import com.example.miniaagent.tool.DefaultToolRegistry;
import com.example.miniaagent.tool.RuleToolSelector;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * DefaultRuntimeLifecycle 单元测试
 * <p>
 * 覆盖：start → execute → finish 正常链路、failed 异常链路、LifecycleStage 与 State 联动。
 */
class DefaultRuntimeLifecycleTest {

    private DefaultRuntimeLifecycle lifecycle;
    private Agent agent;
    private AgentContext context;
    private RuntimeResult result;

    @BeforeEach
    void setUp() {
        // 手动装配 Pipeline（空节点，生命周期测试不关心节点逻辑）
        DefaultPipeline pipeline = new DefaultPipeline(
                List.of(),
                new DefaultToolRegistry(),
                new RuleToolSelector(),
                new DefaultEventBus()
        );
        lifecycle = new DefaultRuntimeLifecycle(pipeline);

        agent = new Agent();
        agent.setId(1L);
        agent.setName("TestAgent");

        context = new AgentContext();
        context.setConversationId("conv-1");
        context.setState(State.CREATED);

        result = new RuntimeResult();
    }

    @Test
    void normalFlow_transitionsStagesAndState() {
        // start
        result = lifecycle.start(agent, context, result);
        assertEquals(LifecycleStage.STARTED, lifecycle.getCurrentStage(context));
        assertEquals(State.RUNNING, context.getState());

        // execute
        result = lifecycle.execute(agent, context, result);
        assertEquals(LifecycleStage.EXECUTING, lifecycle.getCurrentStage(context));

        // finish
        result = lifecycle.finish(agent, context, result);
        assertEquals(LifecycleStage.FINISHED, lifecycle.getCurrentStage(context));
        assertEquals(State.FINISHED, context.getState());
        assertTrue(result.getSuccess());
    }

    @Test
    void failedFlow_setsFailedStageAndState() {
        lifecycle.start(agent, context, result);

        result = lifecycle.failed(agent, context, result, new RuntimeException("boom"));

        assertEquals(LifecycleStage.FAILED, lifecycle.getCurrentStage(context));
        assertEquals(State.FAILED, context.getState());
        assertFalse(result.getSuccess());
        assertTrue(result.getErrorMessage().contains("boom"));
    }

    @Test
    void initialState_isInitialized() {
        assertEquals(LifecycleStage.INITIALIZED, context.getLifecycleStage());
    }

    @Test
    void finish_doesNotOverrideFailure() {
        // 防御契约：失败结果不能被 finish 覆盖成成功
        result.setSuccess(false);
        result.setErrorMessage("No executable tool for action: QUERY_METRIC");

        result = lifecycle.finish(agent, context, result);

        assertFalse(result.getSuccess());
        assertEquals("No executable tool for action: QUERY_METRIC", result.getErrorMessage());
    }

    @Test
    void concurrentContexts_areIsolated() {
        // 两个独立 context 模拟并发请求：Lifecycle 无状态，各自阶段互不干扰
        AgentContext contextB = new AgentContext();
        contextB.setConversationId("conv-2");
        contextB.setState(State.CREATED);

        lifecycle.start(agent, context, result);

        assertEquals(LifecycleStage.STARTED, lifecycle.getCurrentStage(context));
        assertEquals(LifecycleStage.INITIALIZED, lifecycle.getCurrentStage(contextB));
    }
}
