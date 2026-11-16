package com.example.miniaagent.runtime.api.stream;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import com.example.miniaagent.runtime.core.AgentRuntime;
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
 * 流式执行语义单测
 * <p>
 * 控制器里真正需要固定下来的是「跑完发 done 还是 error」，这里用假 sink 覆盖全部分支，
 * 不必写脆弱的 MockMvc 异步断言。
 */
class RuntimeStreamRunnerTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void success_emitsDoneWithAnswerAndStats() {
        RuntimeStreamRunner runner = runner(result -> {
            result.setSuccess(true);
            result.setData("# 结论\n\nCPU 95%，建议扩容");
            result.setTraceId("trace-1");
            result.setDuration(1234L);
            result.setTokenUsage(88L);
            result.setModelName("deepseek-flash");
            result.setToolCalls(3);
        });
        FakeSink sink = new FakeSink();
        sink.answerTruncated = false;

        runner.run(agent(), context(), sink);

        assertEquals(List.of("done"), sink.eventNames(), "成功时不应再发 error");
        Map<String, Object> payload = sink.payloadOf("done");
        assertEquals("# 结论\n\nCPU 95%，建议扩容", payload.get("data"));
        assertEquals(88L, payload.get("tokenUsage"));
        assertEquals("deepseek-flash", payload.get("modelName"));
        assertEquals(3, payload.get("toolCalls"));
        assertEquals(false, payload.get("truncated"));
        assertTrue(sink.completed, "无论成败都必须关闭连接");
    }

    @Test
    void truncatedAnswer_isFlaggedInDone() {
        RuntimeStreamRunner runner = runner(result -> {
            result.setSuccess(true);
            result.setData("半截回答");
        });
        FakeSink sink = new FakeSink();
        sink.answerTruncated = true;

        runner.run(agent(), context(), sink);

        assertEquals(true, sink.payloadOf("done").get("truncated"));
    }

    @Test
    void failedExecution_emitsErrorWithReason() {
        RuntimeStreamRunner runner = runner(result -> {
            result.setSuccess(false);
            result.setErrorMessage("查询指标失败");
        });
        FakeSink sink = new FakeSink();

        runner.run(agent(), context(), sink);

        assertEquals(List.of("error"), sink.eventNames());
        assertEquals("EXECUTION_FAILED", sink.payloadOf("error").get("code"));
        assertEquals("查询指标失败", sink.payloadOf("error").get("message"));
        assertTrue(sink.completed);
    }

    @Test
    void blankAnswer_emitsAnswerEmptyInsteadOfFallingBackToReport() {
        // 作答节点在「一条增量都没有」时会把 data 置空，这里固定住「不回退到报告模板」的语义
        RuntimeStreamRunner runner = runner(result -> {
            result.setSuccess(true);
            result.setData("");
        });
        FakeSink sink = new FakeSink();

        runner.run(agent(), context(), sink);

        assertEquals("ANSWER_EMPTY", sink.payloadOf("error").get("code"));
        assertFalse(sink.eventNames().contains("done"));
    }

    @Test
    void runtimeThrows_emitsInternalError() {
        RuntimeStreamRunner runner = new RuntimeStreamRunner((agent, context) -> {
            throw new IllegalStateException("线程池炸了");
        }, objectMapper);
        FakeSink sink = new FakeSink();

        runner.run(agent(), context(), sink);

        assertEquals("INTERNAL", sink.payloadOf("error").get("code"));
        assertEquals("线程池炸了", sink.payloadOf("error").get("message"));
        assertTrue(sink.completed, "异常路径也必须关闭连接，否则客户端一直挂着");
    }

    @Test
    void nonStringData_isSerializedIntoDoneData() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("cpu", 95);
        RuntimeStreamRunner runner = runner(result -> {
            result.setSuccess(true);
            result.setData(data);
        });
        FakeSink sink = new FakeSink();

        runner.run(agent(), context(), sink);

        assertEquals("{\"cpu\":95}", sink.payloadOf("done").get("data"));
    }

    // ================= 构造辅助 =================

    private RuntimeStreamRunner runner(java.util.function.Consumer<RuntimeResult> customize) {
        AgentRuntime runtime = (agent, context) -> {
            RuntimeResult result = new RuntimeResult();
            customize.accept(result);
            return result;
        };
        return new RuntimeStreamRunner(runtime, objectMapper);
    }

    private Agent agent() {
        Agent agent = new Agent();
        agent.setId(1L);
        agent.setName("测试 Agent");
        return agent;
    }

    private AgentContext context() {
        AgentContext context = new AgentContext();
        context.setTraceId("trace-1");
        return context;
    }

    /**
     * 记录事件名与首个 payload
     */
    private static class FakeSink implements StreamSink {

        private final List<String> names = new ArrayList<>();
        private final Map<String, Object> payloads = new LinkedHashMap<>();
        private boolean completed;
        private boolean answerTruncated;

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
        public boolean isAnswerTruncated() {
            return answerTruncated;
        }

        @Override
        public void complete() {
            completed = true;
        }

        private List<String> eventNames() {
            return names;
        }

        @SuppressWarnings("unchecked")
        private Map<String, Object> payloadOf(String name) {
            return (Map<String, Object>) payloads.get(name);
        }
    }
}
