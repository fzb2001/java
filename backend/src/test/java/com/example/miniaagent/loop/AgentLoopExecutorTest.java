package com.example.miniaagent.loop;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.agent.domain.ConversationTurn;
import com.example.miniaagent.llm.LlmClient;
import com.example.miniaagent.llm.LlmException;
import com.example.miniaagent.llm.LlmMessage;
import com.example.miniaagent.llm.LlmProperties;
import com.example.miniaagent.llm.LlmRequest;
import com.example.miniaagent.llm.LlmResponse;
import com.example.miniaagent.llm.LlmToolCall;
import com.example.miniaagent.memory.domain.ChatMessage;
import com.example.miniaagent.memory.service.MemoryService;
import com.example.miniaagent.planner.model.PlanStatus;
import com.example.miniaagent.planner.model.PlanStepStatus;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import com.example.miniaagent.tool.DefaultToolRegistry;
import com.example.miniaagent.tool.RuleToolSelector;
import com.example.miniaagent.tool.Tool;
import com.example.miniaagent.tool.ToolActionCatalog;
import com.example.miniaagent.tool.model.Capability;
import com.example.miniaagent.tool.model.CapabilityMetadata;
import com.example.miniaagent.tool.model.ToolMetadata;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 工具循环的行为契约
 * <p>
 * 循环模式和计划模式的风险点完全不同：计划模式怕「计划写错」，循环模式怕
 * 「停不下来、错了不报、报错就被吞」。所以这里守的是四件事：
 * <ol>
 *   <li><b>收尾由模型决定</b>：不再返回 tool_calls 即结束，代码不替它判断</li>
 *   <li><b>结果真的回灌了</b>：第二轮请求里能看到上一轮的工具输出</li>
 *   <li><b>工具失败不中断</b>：错误变成 ERROR 消息回灌，模型可以换做法</li>
 *   <li><b>有硬上限</b>：轮次与调用次数到顶就中止，不无限烧 token</li>
 * </ol>
 */
class AgentLoopExecutorTest {

    private CapturingLlmClient llmClient;
    private AgentLoopProperties loopProperties;
    private DefaultToolRegistry registry;
    private AgentLoopExecutor executor;

    @BeforeEach
    void setUp() {
        llmClient = new CapturingLlmClient();
        loopProperties = new AgentLoopProperties();

        registry = new DefaultToolRegistry();
        Capability capability = new Capability();
        capability.setMetadata(CapabilityMetadata.builder()
                .capabilityId("test-tools")
                .name("测试工具")
                .description("用于验证循环")
                .type("TEST")
                .build());
        capability.addTool(new EchoTool(false));
        capability.addTool(new LongOutputTool());
        registry.registerCapability(capability);

        executor = new AgentLoopExecutor(
                llmClient,
                llmProperties(),
                loopProperties,
                registry,
                new RuleToolSelector(),
                new ToolActionCatalog(registry),
                new NoopMemoryService(),
                new ObjectMapper());
    }

    /**
     * 模型调一次工具、看到结果后自行收尾：两轮调用，一次工具执行
     */
    @Test
    void stopsWhenModelStopsRequestingTools() {
        llmClient.script(
                toolCallTurn("call-1", "ECHO", "{\"text\":\"hello\"}"),
                answerTurn("已拿到结果：hello"));

        AgentContext context = context();
        RuntimeResult result = executor.execute(agent(), context, new RuntimeResult());

        assertEquals("已拿到结果：hello", result.getData());
        assertEquals(Boolean.TRUE, result.getSuccess());
        assertEquals(2, llmClient.requests.size(), "调工具一轮 + 作答一轮");
        assertEquals(1, result.getPlan().getSteps().size(), "每次工具调用记一步");
        assertEquals(PlanStatus.FINISHED, result.getPlan().getStatus());
        assertEquals(PlanStepStatus.SUCCESS, result.getPlan().getSteps().get(0).getStatus());
        assertEquals(1, context.getExecutionHistory().getEntries().size());
    }

    /**
     * 第二轮请求必须带上「工具调用」与「工具结果」两条消息，否则模型看不到自己做了什么
     */
    @Test
    void feedsToolResultBackIntoNextTurn() {
        llmClient.script(
                toolCallTurn("call-1", "ECHO", "{\"text\":\"abc\"}"),
                answerTurn("done"));

        executor.execute(agent(), context(), new RuntimeResult());

        List<LlmMessage> secondTurn = llmClient.requests.get(1).getMessages();
        LlmMessage assistantCall = secondTurn.stream()
                .filter(m -> "assistant".equals(m.getRole()) && m.getToolCalls() != null)
                .findFirst()
                .orElseThrow(() -> new AssertionError("缺少 assistant 的 tool_calls 回放"));
        assertEquals("call-1", assistantCall.getToolCalls().get(0).getId());

        LlmMessage toolResult = secondTurn.stream()
                .filter(m -> "tool".equals(m.getRole()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("缺少 tool 结果消息"));
        assertEquals("call-1", toolResult.getToolCallId(), "结果必须按 id 与调用配对");
        assertTrue(toolResult.getContent().contains("abc"), "结果里要有工具真实返回的数据");
    }

    /**
     * 工具抛异常不终止执行：错误回灌，模型可以继续作答，整条任务仍算成功
     */
    @Test
    void toolFailureIsFedBackWithoutAborting() {
        registry = new DefaultToolRegistry();
        Capability capability = new Capability();
        capability.setMetadata(CapabilityMetadata.builder()
                .capabilityId("test-tools").name("测试工具").description("d").type("TEST").build());
        capability.addTool(new EchoTool(true));
        capability.addTool(new LongOutputTool());
        registry.registerCapability(capability);
        executor = rebuildExecutor();

        llmClient.script(
                toolCallTurn("call-1", "ECHO", "{\"text\":\"x\"}"),
                answerTurn("工具报错了，我改用另一种说法回答"));

        AgentContext context = context();
        RuntimeResult result = executor.execute(agent(), context, new RuntimeResult());

        assertEquals(Boolean.TRUE, result.getSuccess(), "工具失败不等于任务失败，这是循环的关键语义");
        String toolContent = llmClient.requests.get(1).getMessages().stream()
                .filter(m -> "tool".equals(m.getRole()))
                .findFirst()
                .orElseThrow()
                .getContent();
        assertTrue(toolContent.startsWith("ERROR:"), "失败要以 ERROR 前缀回灌，模型才认得出");

        assertEquals(1, context.getExecutionHistory().getEntries().size());
        assertFalse(context.getExecutionHistory().getEntries().get(0).isSuccess());
        assertEquals("boom", context.getExecutionHistory().getEntries().get(0).getErrorMessage());
    }

    /**
     * 模型点了一个不存在的工具：当成工具错误回灌，而不是抛异常结束
     */
    @Test
    void unknownToolIsReportedToModel() {
        llmClient.script(
                toolCallTurn("call-1", "NOT_A_TOOL", "{}"),
                answerTurn("没有这个工具，我直接回答"));

        RuntimeResult result = executor.execute(agent(), context(), new RuntimeResult());

        assertEquals(Boolean.TRUE, result.getSuccess());
        String toolContent = llmClient.requests.get(1).getMessages().stream()
                .filter(m -> "tool".equals(m.getRole()))
                .findFirst()
                .orElseThrow()
                .getContent();
        assertTrue(toolContent.contains("没有匹配的工具"), "要明确告诉模型这个工具不存在");
    }

    /**
     * 参数不是合法 JSON：同样回灌给模型纠正，不中断
     */
    @Test
    void invalidArgumentsAreReportedToModel() {
        llmClient.script(
                toolCallTurn("call-1", "ECHO", "{not-json"),
                answerTurn("参数格式有问题，我重试一次"));

        RuntimeResult result = executor.execute(agent(), context(), new RuntimeResult());

        assertEquals(Boolean.TRUE, result.getSuccess());
        String toolContent = llmClient.requests.get(1).getMessages().stream()
                .filter(m -> "tool".equals(m.getRole()))
                .findFirst()
                .orElseThrow()
                .getContent();
        assertTrue(toolContent.contains("参数不是合法 JSON"));
    }

    /**
     * 模型一直要调工具：轮次上限必须兜住，不能无限循环
     */
    @Test
    void abortsWhenTurnsExceeded() {
        loopProperties.setMaxTurns(2);
        llmClient.script(
                toolCallTurn("c1", "ECHO", "{\"text\":\"a\"}"),
                toolCallTurn("c2", "ECHO", "{\"text\":\"b\"}"),
                toolCallTurn("c3", "ECHO", "{\"text\":\"c\"}"));

        AgentContext context = context();
        LlmException error = assertThrows(LlmException.class,
                () -> executor.execute(agent(), context, new RuntimeResult()));

        assertTrue(error.getMessage().contains("上限"), "错误信息要说明是轮次上限");
        assertEquals(2, llmClient.requests.size(), "上限为 2 时只应发起 2 轮调用，第 3 轮之前就该中止");
        assertEquals(2, context.getExecutionHistory().getEntries().size(), "已执行的工具步骤仍要留痕");
    }

    /**
     * 工具输出过长必须截断：否则两轮就能把上下文挤爆
     */
    @Test
    void toolResultIsTruncatedBeforeFeedingBack() {
        loopProperties.setMaxToolResultChars(60);
        llmClient.script(
                toolCallTurn("call-1", "LONG", "{}"),
                answerTurn("ok"));

        executor.execute(agent(), context(), new RuntimeResult());

        String toolContent = llmClient.requests.get(1).getMessages().stream()
                .filter(m -> "tool".equals(m.getRole()))
                .findFirst()
                .orElseThrow()
                .getContent();
        assertTrue(toolContent.contains("已截断"), "截断要有明确标记，模型才知道内容不全");
        assertTrue(toolContent.length() < 200, "截断后长度应受控，实际 " + toolContent.length());
    }

    /**
     * 一轮里多个工具调用必须都执行，并按顺序回灌
     */
    @Test
    void executesMultipleToolCallsInOneTurn() {
        llmClient.script(
                new LlmResponse("", "fake", "tool_calls", null, List.of(
                        new LlmToolCall("c1", "ECHO", "{\"text\":\"a\"}"),
                        new LlmToolCall("c2", "ECHO", "{\"text\":\"b\"}"))),
                answerTurn("两个都拿到了"));

        RuntimeResult result = executor.execute(agent(), context(), new RuntimeResult());

        assertEquals(2, result.getPlan().getSteps().size());
        long toolMessages = llmClient.requests.get(1).getMessages().stream()
                .filter(m -> "tool".equals(m.getRole()))
                .count();
        assertEquals(2, toolMessages, "并行调用要各自回灌一条结果");
    }

    // ------------------------------------------------------------------ 测试替身

    private AgentLoopExecutor rebuildExecutor() {
        return new AgentLoopExecutor(
                llmClient,
                llmProperties(),
                loopProperties,
                registry,
                new RuleToolSelector(),
                new ToolActionCatalog(registry),
                new NoopMemoryService(),
                new ObjectMapper());
    }

    private LlmProperties llmProperties() {
        LlmProperties properties = new LlmProperties();
        properties.setEnabled(true);
        properties.setBaseUrl("http://localhost:1/v1");
        properties.setModel("test-model");
        properties.setHistoryMaxChars(1200);
        return properties;
    }

    private LlmResponse toolCallTurn(String id, String name, String arguments) {
        return new LlmResponse("", "fake", "tool_calls", null,
                List.of(new LlmToolCall(id, name, arguments)));
    }

    private LlmResponse answerTurn(String content) {
        return new LlmResponse(content, "fake", "stop", null, List.of());
    }

    private Agent agent() {
        Agent agent = new Agent();
        agent.setId(1L);
        agent.setName("测试Agent");
        agent.setDescription("用于验证循环");
        return agent;
    }

    private AgentContext context() {
        AgentContext context = new AgentContext();
        context.setUserInput("帮我看看");
        context.setTraceId("trace-loop");
        context.setAgentId(1L);
        return context;
    }

    /**
     * 按脚本顺序返回响应，并记录每次请求
     */
    private static class CapturingLlmClient implements LlmClient {

        private final Deque<LlmResponse> scripted = new ArrayDeque<>();
        private final List<LlmRequest> requests = new ArrayList<>();

        void script(LlmResponse... responses) {
            scripted.clear();
            scripted.addAll(List.of(responses));
        }

        @Override
        public LlmResponse chat(LlmRequest request) {
            requests.add(request);
            LlmResponse next = scripted.poll();
            if (next == null) {
                throw new LlmException("脚本已用尽，但模型仍被调用（第 " + requests.size() + " 次）");
            }
            return next;
        }
    }

    /**
     * 回声工具：可以配置成永远失败，用来验证错误回灌
     */
    private static class EchoTool implements Tool {

        private final boolean failing;

        EchoTool(boolean failing) {
            this.failing = failing;
        }

        @Override
        public String getAction() {
            return "ECHO";
        }

        @Override
        public ToolMetadata getMetadata() {
            return ToolMetadata.builder()
                    .toolId("echo")
                    .name("回声")
                    .description("原样返回输入")
                    .inputSchema(Map.of("text", "String，文本（可选）"))
                    .outputSchema(Map.of("echo", "String，原样返回的文本"))
                    .build();
        }

        @Override
        public Object execute(Map<String, Object> input) {
            if (failing) {
                throw new IllegalStateException("boom");
            }
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("echo", input == null ? null : input.get("text"));
            return result;
        }
    }

    /**
     * 长输出工具：验证回灌前的截断
     */
    private static class LongOutputTool implements Tool {

        @Override
        public String getAction() {
            return "LONG";
        }

        @Override
        public ToolMetadata getMetadata() {
            return ToolMetadata.builder()
                    .toolId("long")
                    .name("长输出")
                    .description("返回超长文本")
                    .outputSchema(Map.of("text", "String，超长文本"))
                    .build();
        }

        @Override
        public Object execute(Map<String, Object> input) {
            return "L".repeat(500);
        }
    }

    /**
     * 无副作用的记忆实现：循环测试不关心落库
     */
    private static class NoopMemoryService implements MemoryService {

        @Override
        public List<ConversationTurn> loadWindow(String conversationId) {
            return List.of();
        }

        @Override
        public void appendUserMessage(String conversationId, Long agentId, String userId,
                                      String content, String traceId) {
        }

        @Override
        public void appendAssistantMessage(String conversationId, Long agentId, String userId,
                                           String content, String traceId) {
        }

        @Override
        public List<ChatMessage> listMessages(String conversationId, int limit) {
            return List.of();
        }

        @Override
        public boolean isAccessibleBy(String conversationId, String userId) {
            return true;
        }
    }
}
