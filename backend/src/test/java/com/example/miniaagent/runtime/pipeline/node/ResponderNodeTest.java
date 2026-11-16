package com.example.miniaagent.runtime.pipeline.node;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.agent.domain.ConversationTurn;
import com.example.miniaagent.llm.LlmClient;
import com.example.miniaagent.llm.LlmException;
import com.example.miniaagent.llm.LlmProperties;
import com.example.miniaagent.llm.LlmRequest;
import com.example.miniaagent.llm.LlmResponse;
import com.example.miniaagent.llm.LlmStreamHandler;
import com.example.miniaagent.llm.LlmUsage;
import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.model.PlanStep;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import com.example.miniaagent.runtime.progress.ExecutionProgressListener;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 作答节点测试
 * <p>
 * 覆盖三类路径：
 * 1. 前置条件不满足 / 同步路径失败 → 保持原样（兼容底线）
 * 2. 同步作答 → 替换 data，markdown 标记原样保留
 * 3. 流式作答 → 增量回调、聚合、中断与取消的收口规则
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

    /**
     * 计划有步骤却一个结果都没拿到 = 工具失败：不能用常识掩盖，也不该把异常藏进回答
     */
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
    void markdown_isPreservedVerbatim() {
        String answer = "### 结论\n\n- **内存** 88%，超过 85% 阈值\n\n| 指标 | 值 |\n|---|---|\n| CPU | 71% |\n\n```sh\nfree -h\n```";
        FakeLlmClient client = new FakeLlmClient(answer);
        ResponderNode node = new ResponderNode(client, properties(true, true), objectMapper);

        RuntimeResult result = node.execute(agent(), context(), successfulResult(REPORT));

        assertEquals(answer, result.getData(), "前端按 markdown 渲染，后端不得再删标记");
    }

    // ================= 空计划（判定不需要工具） =================

    @Test
    void emptyPlan_answersWithGeneralKnowledge() {
        FakeLlmClient client = new FakeLlmClient("本次未查询实时监控数据，以下为通用说明。");
        ResponderNode node = new ResponderNode(client, properties(true, true), objectMapper);

        RuntimeResult result = node.execute(agent(), emptyPlanContext(), successfulResult(null));

        assertEquals(1, client.calls, "空计划必须仍然调用模型作答，而不是直接返回");
        assertEquals("本次未查询实时监控数据，以下为通用说明。", result.getData());
    }

    @Test
    void emptyPlan_userPromptHasNoToolPlaceholder() {
        FakeLlmClient client = new FakeLlmClient("好的");
        ResponderNode node = new ResponderNode(client, properties(true, true), objectMapper);

        node.execute(agent(), emptyPlanContext(), successfulResult(null));

        String userPrompt = client.lastRequest.getMessages().get(1).getContent();
        assertTrue(userPrompt.contains("本次没有调用任何工具"), "要明确告诉模型没有工具结果，而不是留一段空的");
        assertFalse(userPrompt.contains("[QUERY_METRIC]"), "空计划不该出现任何工具标签");
    }

    @Test
    void emptyPlan_systemPromptRequiresDisclaimer() {
        FakeLlmClient client = new FakeLlmClient("好的");
        ResponderNode node = new ResponderNode(client, properties(true, true), objectMapper);

        node.execute(agent(), emptyPlanContext(), successfulResult(null));

        String systemPrompt = client.lastRequest.getMessages().get(0).getContent();
        assertTrue(systemPrompt.contains("未查询实时监控数据"), "必须要求声明未查询，避免用户把建议当实测");
        assertTrue(systemPrompt.contains("不得编造"), "必须禁止编造具体数值");
    }

    @Test
    void emptyPlan_keepsDataPromptForToolPath() {
        // 对照：有工具结果时 system prompt 不应带上「无实时数据」那套规则
        FakeLlmClient client = new FakeLlmClient("报告");
        ResponderNode node = new ResponderNode(client, properties(true, true), objectMapper);

        node.execute(agent(), context(), successfulResult(REPORT));

        String systemPrompt = client.lastRequest.getMessages().get(0).getContent();
        assertFalse(systemPrompt.contains("未查询实时监控数据"), "有数据时不应声明未查询");
        assertTrue(systemPrompt.contains("数值只能来自"), "有数据时仍走原有规则");
    }

    @Test
    void emptyPlan_streamsAnswerAndAggregates() {
        FakeLlmClient client = FakeLlmClient.streaming("本次未查询实时数据，", "以下为通用建议。");
        RecordingListener listener = new RecordingListener();
        ResponderNode node = new ResponderNode(client, properties(true, true), objectMapper);

        AgentContext context = emptyPlanContext();
        context.setProgressListener(listener);

        RuntimeResult result = node.execute(agent(), context, successfulResult(null));

        assertEquals("本次未查询实时数据，以下为通用建议。", result.getData());
        assertEquals(2, listener.deltas.size(), "空计划的流式路径同样要逐片推送");
        assertEquals(1, client.streamCalls);
    }

    // ================= 流式路径 =================

    @Test
    void streaming_pushesDeltasAndAggregatesData() {
        FakeLlmClient client = FakeLlmClient.streaming("**CPU** ", "95%", "，先扩容。");
        RecordingListener listener = new RecordingListener();
        ResponderNode node = new ResponderNode(client, properties(true, true), objectMapper);

        AgentContext context = context();
        context.setProgressListener(listener);

        RuntimeResult result = node.execute(agent(), context, successfulResult(REPORT));

        assertEquals("**CPU** 95%，先扩容。", result.getData(), "data 应等于增量拼接结果");
        assertEquals(List.of("**CPU** ", "95%", "，先扩容。"), listener.deltas, "增量顺序必须与模型输出一致");
        assertEquals(0, client.calls, "流式路径不应再走阻塞调用");
        assertEquals(1, client.streamCalls);
        assertFalse(listener.truncated, "正常结束不应标记截断");
    }

    @Test
    void streaming_notSupported_fallsBackToBlockingCall() {
        // deltas 为 null 表示该客户端不支持流式：streamChat 直接抛异常，且没有任何增量
        FakeLlmClient client = new FakeLlmClient("阻塞回答");
        RecordingListener listener = new RecordingListener();
        ResponderNode node = new ResponderNode(client, properties(true, true), objectMapper);

        AgentContext context = context();
        context.setProgressListener(listener);

        RuntimeResult result = node.execute(agent(), context, successfulResult(REPORT));

        assertEquals("阻塞回答", result.getData(), "零增量失败应退回阻塞调用，而不是给出空回答");
        assertEquals(1, client.streamCalls);
        assertEquals(1, client.calls);
    }

    @Test
    void streaming_partialFailure_keepsWrittenText() {
        FakeLlmClient client = FakeLlmClient.streaming("第一段", "第二段");
        client.streamFailWith = new LlmException("连接被重置");
        RecordingListener listener = new RecordingListener();
        ResponderNode node = new ResponderNode(client, properties(true, true), objectMapper);

        AgentContext context = context();
        context.setProgressListener(listener);

        RuntimeResult result = node.execute(agent(), context, successfulResult(REPORT));

        assertEquals("第一段第二段", result.getData(), "已推给前端的增量无法撤回，保留半截比清空更符合预期");
        assertTrue(listener.truncated, "中断要标记 truncated");
        assertTrue(Boolean.TRUE.equals(result.getSuccess()), "作答中断不能把执行判成失败");
    }

    @Test
    void streaming_cancelled_keepsPartialText() {
        FakeLlmClient client = FakeLlmClient.streaming("第一段", "第二段");
        RecordingListener listener = new RecordingListener();
        listener.cancelAfter = 1;
        ResponderNode node = new ResponderNode(client, properties(true, true), objectMapper);

        AgentContext context = context();
        context.setProgressListener(listener);

        RuntimeResult result = node.execute(agent(), context, successfulResult(REPORT));

        assertEquals("第一段", result.getData(), "取消后不应继续累加");
        assertTrue(listener.truncated);
    }

    @Test
    void streaming_zeroDeltasAndBlockingAlsoFails_leavesEmptyData() {
        // 流式：一条增量都没有；阻塞：也失败 → 不能退回工具报告（那正是要消灭的形态）
        FakeLlmClient client = new FakeLlmClient(null);
        client.failWith = new LlmException("模型不可用");
        RecordingListener listener = new RecordingListener();
        ResponderNode node = new ResponderNode(client, properties(true, true), objectMapper);

        AgentContext context = context();
        context.setProgressListener(listener);

        RuntimeResult result = node.execute(agent(), context, successfulResult(REPORT));

        assertEquals("", result.getData(), "没有任何模型输出时，不能把报告模板当成回答");
        assertTrue(listener.truncated);
        assertTrue(Boolean.TRUE.equals(result.getSuccess()), "作答失败不改变执行结果");
    }

    @Test
    void noopListener_usesBlockingChatOnly() {
        FakeLlmClient client = FakeLlmClient.streaming("流式回答");
        ResponderNode node = new ResponderNode(client, properties(true, true), objectMapper);

        // 同步接口不注入监听器 → AgentContext 默认 NOOP → streamsAnswer() 为 false
        RuntimeResult result = node.execute(agent(), context(), successfulResult(REPORT));

        assertEquals("阻塞回答", result.getData());
        assertEquals(0, client.streamCalls, "同步路径不得走流式");
        assertEquals(1, client.calls);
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
        plan.setSteps(new ArrayList<>(List.of(query, report)));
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

    /**
     * 空计划：Planner 判定本次不需要调用工具
     */
    private AgentContext emptyPlanContext() {
        AgentContext context = new AgentContext();
        context.setUserInput("你好");
        context.setTraceId("trace-empty");

        ExecutionPlan plan = new ExecutionPlan();
        plan.setPlanId("plan-empty");
        plan.setName("直接回答");
        plan.setSteps(new ArrayList<>());
        context.setExecutionPlan(plan);
        return context;
    }

    /**
     * 同步作答返回「阻塞回答」，流式按给定增量逐条推送
     */
    private static class FakeLlmClient implements LlmClient {

        private final String content;
        private List<String> deltas;
        private int calls;
        private int streamCalls;
        private LlmRequest lastRequest;
        private RuntimeException failWith;
        private RuntimeException streamFailWith;

        private FakeLlmClient(String content) {
            this.content = content;
        }

        private static FakeLlmClient streaming(String... deltas) {
            FakeLlmClient client = new FakeLlmClient("阻塞回答");
            client.deltas = List.of(deltas);
            return client;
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

        @Override
        public LlmResponse streamChat(LlmRequest request, LlmStreamHandler handler) {
            streamCalls++;
            lastRequest = request;
            if (deltas == null) {
                // 模拟「该 provider 不支持流式」：走 LlmClient 的 default 实现语义
                throw new LlmException("provider 不支持流式输出");
            }
            StringBuilder aggregated = new StringBuilder();
            for (String delta : deltas) {
                handler.onContent(delta);
                aggregated.append(delta);
                if (handler.isCancelled()) {
                    break;
                }
            }
            if (streamFailWith != null) {
                throw streamFailWith;
            }
            return LlmResponse.builder()
                    .content(aggregated.toString())
                    .model("fake-model")
                    .finishReason("stop")
                    .usage(LlmUsage.builder().totalTokens(42).build())
                    .build();
        }
    }

    /**
     * 记录增量并可按需取消
     */
    private static class RecordingListener implements ExecutionProgressListener {

        private final List<String> deltas = new ArrayList<>();
        private boolean truncated;
        private int cancelAfter = -1;

        @Override
        public boolean streamsAnswer() {
            return true;
        }

        @Override
        public void onAnswerDelta(String delta) {
            deltas.add(delta);
        }

        @Override
        public void onAnswerFinished(String fullText, boolean truncated) {
            this.truncated = truncated;
        }

        @Override
        public boolean isCancelled() {
            return cancelAfter > 0 && deltas.size() >= cancelAfter;
        }
    }
}
