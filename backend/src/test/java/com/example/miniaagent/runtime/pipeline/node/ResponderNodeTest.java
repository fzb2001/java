package com.example.miniaagent.runtime.pipeline.node;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.agent.domain.ConversationTurn;
import com.example.miniaagent.llm.LlmClient;
import com.example.miniaagent.llm.LlmException;
import com.example.miniaagent.llm.LlmProperties;
import com.example.miniaagent.llm.LlmRequest;
import com.example.miniaagent.llm.LlmResponse;
import com.example.miniaagent.llm.LlmUsage;
import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.model.PlanStep;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 作答节点测试
 * <p>
 * 覆盖四类情况：未启用 / 前置条件不满足时保持原样；正常作答替换 data；
 * 模型异常或空输出时降级为原始工具输出；提示词确实带上了历史与工具结果。
 */
class ResponderNodeTest {

    private static final String REPORT = """
            ========== 服务器指标分析报告 ==========
            服务器:   server-001
            CPU 使用率: 95%
            健康状态: CRITICAL
            ========================================
            """;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void disabled_keepsOriginalData() {
        FakeLlmClient client = new FakeLlmClient("修复建议");
        ResponderNode node = new ResponderNode(client, properties(false, true), objectMapper);

        RuntimeResult result = node.execute(agent(), context(), successfulResult(REPORT));

        assertEquals(REPORT, result.getData(), "未启用时应保持最后一步的工具输出");
        assertEquals(0, client.calls);
    }

    @Test
    void answerDisabled_keepsOriginalData() {
        FakeLlmClient client = new FakeLlmClient("修复建议");
        ResponderNode node = new ResponderNode(client, properties(true, false), objectMapper);

        RuntimeResult result = node.execute(agent(), context(), successfulResult(REPORT));

        assertEquals(REPORT, result.getData());
        assertEquals(0, client.calls);
    }

    @Test
    void failedExecution_doesNotCallLlm() {
        FakeLlmClient client = new FakeLlmClient("修复建议");
        ResponderNode node = new ResponderNode(client, properties(true, true), objectMapper);

        RuntimeResult failed = successfulResult(REPORT);
        failed.setSuccess(false);
        failed.setErrorMessage("工具超时");

        RuntimeResult result = node.execute(agent(), context(), failed);

        assertEquals(0, client.calls, "执行失败时不应让模型编造解释");
        assertEquals(REPORT, result.getData());
    }

    @Test
    void blankUserInput_skips() {
        FakeLlmClient client = new FakeLlmClient("修复建议");
        ResponderNode node = new ResponderNode(client, properties(true, true), objectMapper);

        AgentContext context = context();
        context.setUserInput("   ");

        node.execute(agent(), context, successfulResult(REPORT));

        assertEquals(0, client.calls);
    }

    @Test
    void noStepResults_skips() {
        FakeLlmClient client = new FakeLlmClient("修复建议");
        ResponderNode node = new ResponderNode(client, properties(true, true), objectMapper);

        AgentContext context = context();
        ExecutionPlan plan = context.getExecutionPlan();
        plan.getSteps().forEach(step -> step.setResult(null));

        RuntimeResult result = node.execute(agent(), context, successfulResult(REPORT));

        assertEquals(0, client.calls);
        assertEquals(REPORT, result.getData());
    }

    @Test
    void normalAnswer_replacesData() {
        FakeLlmClient client = new FakeLlmClient("  CPU 已到 95%，先扩容或限流，再观察 10 分钟。  ");
        ResponderNode node = new ResponderNode(client, properties(true, true), objectMapper);

        RuntimeResult result = node.execute(agent(), context(), successfulResult(REPORT));

        assertEquals(1, client.calls);
        assertEquals("CPU 已到 95%，先扩容或限流，再观察 10 分钟。", result.getData(),
                "作答结果应替换工具原始输出并去掉首尾空白");
    }

    @Test
    void llmFailure_fallsBackToOriginalData() {
        FakeLlmClient throwing = new FakeLlmClient(null);
        throwing.failWith = new LlmException("连接超时");
        ResponderNode node = new ResponderNode(throwing, properties(true, true), objectMapper);

        RuntimeResult result = node.execute(agent(), context(), successfulResult(REPORT));

        assertEquals(REPORT, result.getData(), "模型失败时应保留工具原始输出");
        assertTrue(Boolean.TRUE.equals(result.getSuccess()), "作答失败不能改变执行结果");
    }

    @Test
    void blankAnswer_fallsBackToOriginalData() {
        FakeLlmClient client = new FakeLlmClient("   ");
        ResponderNode node = new ResponderNode(client, properties(true, true), objectMapper);

        RuntimeResult result = node.execute(agent(), context(), successfulResult(REPORT));

        assertEquals(REPORT, result.getData());
    }

    @Test
    void prompt_containsHistoryAndStepResults() {
        FakeLlmClient client = new FakeLlmClient("修复建议");
        ResponderNode node = new ResponderNode(client, properties(true, true), objectMapper);

        AgentContext context = context();
        context.setConversationHistory(List.of(
                new ConversationTurn("user", "检查 server-001"),
                new ConversationTurn("assistant", "CPU 95%，CRITICAL")));
        context.setUserInput("那怎么修复？");

        node.execute(agent(), context, successfulResult(REPORT));

        String userPrompt = client.lastRequest.getMessages().stream()
                .filter(message -> "user".equals(message.getRole()))
                .map(message -> message.getContent())
                .findFirst()
                .orElseThrow();

        assertTrue(userPrompt.contains("那怎么修复？"), "提示词必须带上当前问题");
        assertTrue(userPrompt.contains("CPU 95%"), "提示词必须带上历史对话");
        assertTrue(userPrompt.contains("[GENERATE_REPORT]"), "提示词必须带上工具结果");
        assertTrue(userPrompt.contains("server-001"), "工具结果里的数值要原样传进去");
        assertNotNull(client.lastRequest.getMessages().get(0).getContent());
    }

    @Test
    void structuredStepResult_isSerializedToJson() {
        FakeLlmClient client = new FakeLlmClient("修复建议");
        ResponderNode node = new ResponderNode(client, properties(true, true), objectMapper);

        AgentContext context = context();
        PlanStep queryStep = context.getExecutionPlan().getSteps().get(0);
        queryStep.setResult(Map.of("serverId", "server-003", "cpu", 71));

        node.execute(agent(), context, successfulResult(REPORT));

        String userPrompt = client.lastRequest.getMessages().get(1).getContent();
        assertTrue(userPrompt.contains("\"serverId\":\"server-003\""), "结构化结果应转为 JSON");
    }

    @Test
    void reportPreamble_isStripped() {
        FakeLlmClient client = new FakeLlmClient("生成报告：\n\n" + REPORT);
        ResponderNode node = new ResponderNode(client, properties(true, true), objectMapper);

        RuntimeResult result = node.execute(agent(), context(), successfulResult(REPORT));

        String data = String.valueOf(result.getData());
        assertTrue(data.startsWith("=========="), "报告应从分隔线开始，否则前端认不出结构");
        assertFalse(data.contains("生成报告："), "短前缀应被裁掉");
    }

    @Test
    void normalAnswer_isNotStripped() {
        String answer = "建议先扩容，再观察十分钟。报告结尾的 ========== 仅供参考。";
        FakeLlmClient client = new FakeLlmClient(answer);
        ResponderNode node = new ResponderNode(client, properties(true, true), objectMapper);

        RuntimeResult result = node.execute(agent(), context(), successfulResult(REPORT));

        assertEquals(answer, result.getData(), "非报告开头的回答必须原样保留");
    }

    @Test
    void codeFences_areRemoved() {
        FakeLlmClient client = new FakeLlmClient("先执行：\n```sh\nfree -h\n```\n再看 swap。");
        ResponderNode node = new ResponderNode(client, properties(true, true), objectMapper);

        RuntimeResult result = node.execute(agent(), context(), successfulResult(REPORT));

        String data = String.valueOf(result.getData());
        assertFalse(data.contains("```"), "代码围栏在纯文本界面会显示成裸反引号");
        assertTrue(data.contains("free -h"), "围栏内的命令要保留");
    }

    @Test
    void inlineMarkdown_isFlattened() {
        FakeLlmClient client = new FakeLlmClient("1. **检查内存**\n2. 用 `top` 查看");
        ResponderNode node = new ResponderNode(client, properties(true, true), objectMapper);

        RuntimeResult result = node.execute(agent(), context(), successfulResult(REPORT));

        String data = String.valueOf(result.getData());
        assertFalse(data.contains("**"), "纯文本界面不该出现加粗标记");
        assertTrue(data.contains("检查内存"));
        assertTrue(data.contains("用 top 查看"), "行内代码只去掉反引号");
    }

    // ================= 构造辅助 =================

    private LlmProperties properties(boolean enabled, boolean answerEnabled) {
        LlmProperties properties = new LlmProperties();
        properties.setEnabled(enabled);
        properties.setAnswerEnabled(answerEnabled);
        properties.setBaseUrl("http://localhost:11434/v1");
        properties.setModel("test-model");
        properties.setHistoryMaxChars(1200);
        return properties;
    }

    private Agent agent() {
        Agent agent = new Agent();
        agent.setId(1L);
        agent.setName("服务器监控Agent");
        return agent;
    }

    private AgentContext context() {
        AgentContext context = new AgentContext();
        context.setUserInput("那怎么修复？");
        context.setTraceId("trace-test");

        PlanStep query = new PlanStep();
        query.setStepId("step-1");
        query.setAction("QUERY_METRIC");
        query.setResult(Map.of("serverId", "server-001", "cpu", 95));

        PlanStep report = new PlanStep();
        report.setStepId("step-2");
        report.setAction("GENERATE_REPORT");
        report.setResult(REPORT);

        ExecutionPlan plan = new ExecutionPlan();
        plan.setPlanId("plan-test");
        plan.setSteps(new java.util.ArrayList<>(List.of(query, report)));
        context.setExecutionPlan(plan);
        return context;
    }

    private RuntimeResult successfulResult(Object data) {
        RuntimeResult result = new RuntimeResult();
        result.setSuccess(true);
        result.setData(data);
        result.setTraceId("trace-test");
        return result;
    }

    private static class FakeLlmClient implements LlmClient {

        private final String content;
        private int calls;
        private LlmRequest lastRequest;
        private RuntimeException failWith;

        private FakeLlmClient(String content) {
            this.content = content;
        }

        @Override
        public LlmResponse chat(LlmRequest request) {
            calls++;
            lastRequest = request;
            if (failWith != null) {
                throw failWith;
            }
            return LlmResponse.builder()
                    .content(content)
                    .model("fake-model")
                    .finishReason("stop")
                    .usage(LlmUsage.builder().totalTokens(42).build())
                    .build();
        }
    }
}
