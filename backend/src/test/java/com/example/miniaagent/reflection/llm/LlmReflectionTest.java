package com.example.miniaagent.reflection.llm;

import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.llm.LlmClient;
import com.example.miniaagent.llm.LlmException;
import com.example.miniaagent.llm.LlmProperties;
import com.example.miniaagent.llm.LlmRequest;
import com.example.miniaagent.llm.LlmResponse;
import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.model.PlanStep;
import com.example.miniaagent.reflection.core.ReflectionAction;
import com.example.miniaagent.reflection.core.ReflectionRequest;
import com.example.miniaagent.reflection.core.ReflectionVerdict;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 基于 LLM 的反思：解析与降级
 * <p>
 * 重点不是「模型答得准不准」，而是「任何异常输入都不会让执行链陷入重试或崩溃」：
 * 空输出、脏输出、未知动作、调用异常、未启用，全部必须落到 ABORT。
 */
class LlmReflectionTest {

    private FakeLlmClient client;
    private LlmProperties properties;
    private LlmReflection reflection;
    private AgentContext context;

    @BeforeEach
    void setUp() {
        client = new FakeLlmClient("{\"action\":\"ABORT\",\"reason\":\"failed\"}");
        properties = new LlmProperties();
        properties.setEnabled(true);
        properties.setBaseUrl("https://open.bigmodel.cn/api/paas/v4");
        properties.setModel("glm-4.7");
        reflection = new LlmReflection(client, properties, new ObjectMapper());
        context = new AgentContext();
        context.setTraceId("t-1");
    }

    @Test
    void parsesRetry() {
        client.content = "{\"action\":\"retry\",\"reason\":\"连接超时，疑似瞬时抖动\"}";

        ReflectionVerdict verdict = reflection.decide(request(), context);

        assertEquals(ReflectionAction.RETRY, verdict.action());
        assertTrue(verdict.reason().contains("瞬时"));
        assertTrue(verdict.canRetry());
    }

    @Test
    void parsesSwitchToolWithSuggestion() {
        client.content = "{\"action\":\"SWITCH_TOOL\",\"reason\":\"工具不可用\",\"suggestedTool\":\"tool-b\"}";

        ReflectionVerdict verdict = reflection.decide(request(), context);

        assertEquals(ReflectionAction.SWITCH_TOOL, verdict.action());
        assertEquals("tool-b", verdict.suggestedTool());
    }

    @Test
    void parsesAbort() {
        client.content = "{\"action\":\"ABORT\",\"reason\":\"参数缺失\"}";

        ReflectionVerdict verdict = reflection.decide(request(), context);

        assertEquals(ReflectionAction.ABORT, verdict.action());
        assertFalse(verdict.canRetry());
    }

    @Test
    void markdownFence_isTolerated() {
        client.content = """
                好的，判断如下：
                ```json
                {"action":"RETRY","reason":"限流"}
                ```
                """;

        assertEquals(ReflectionAction.RETRY, reflection.decide(request(), context).action());
    }

    @Test
    void unknownAction_fallsBackToAbort() {
        client.content = "{\"action\":\"REPLAN\",\"reason\":\"想重新规划\"}";

        ReflectionVerdict verdict = reflection.decide(request(), context);

        assertEquals(ReflectionAction.ABORT, verdict.action());
        assertTrue(verdict.reason().contains("无法识别"));
    }

    @Test
    void invalidJson_fallsBackToAbort() {
        client.content = "我觉得应该再试一次";

        assertEquals(ReflectionAction.ABORT, reflection.decide(request(), context).action());
    }

    @Test
    void emptyContent_fallsBackToAbort() {
        client.content = "";

        assertEquals(ReflectionAction.ABORT, reflection.decide(request(), context).action());
    }

    /**
     * 反思自己失败时绝不能抛：调用方会把它当成执行失败，但那本来只是一次增强尝试
     */
    @Test
    void clientFailure_fallsBackToAbort() {
        client.failure = new LlmException("connect refused");

        ReflectionVerdict verdict = reflection.decide(request(), context);

        assertEquals(ReflectionAction.ABORT, verdict.action());
        assertTrue(verdict.reason().contains("反思调用失败"));
    }

    @Test
    void llmDisabled_doesNotCallModel() {
        properties.setEnabled(false);

        ReflectionVerdict verdict = reflection.decide(request(), context);

        assertEquals(ReflectionAction.ABORT, verdict.action());
        assertEquals(0, client.calls, "未启用时不应发起模型调用");
    }

    private ReflectionRequest request() {
        ExecutionPlan plan = new ExecutionPlan();
        plan.setPlanId("plan-1");
        plan.setGoal("查一下 server-003 的负载");

        PlanStep step = new PlanStep();
        step.setStepId("s1");
        step.setName("查询指标");
        step.setAction("QUERY_METRIC");

        return new ReflectionRequest(plan, step, 0, "metric-analysis", "query-metric",
                "I/O error: connect timed out", List.of("query-metric-deep"));
    }

    /**
     * 可控的模型替身：要么返回固定文本，要么按需失败
     */
    private static class FakeLlmClient implements LlmClient {

        private String content;
        private RuntimeException failure;
        private int calls;

        private FakeLlmClient(String content) {
            this.content = content;
        }

        @Override
        public LlmResponse chat(LlmRequest request) {
            calls++;
            if (failure != null) {
                throw failure;
            }
            return LlmResponse.builder()
                    .content(content)
                    .model("fake-model")
                    .finishReason("stop")
                    .build();
        }
    }
}
