package com.example.miniaagent.runtime.api.controller;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.service.AgentAccessGuard;
import com.example.miniaagent.agent.service.AgentService;
import com.example.miniaagent.common.exception.GlobalExceptionHandler;
import com.example.miniaagent.memory.service.ConversationAccessGuard;
import com.example.miniaagent.memory.service.MemoryService;
import com.example.miniaagent.runtime.api.config.RuntimeStreamProperties;
import com.example.miniaagent.runtime.api.dto.RuntimeExecuteRequest;
import com.example.miniaagent.runtime.api.stream.StreamSink;
import com.example.miniaagent.runtime.api.stream.StreamSinkFactory;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import com.example.miniaagent.runtime.core.AgentRuntime;
import com.example.miniaagent.support.TestUsers;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 流式控制器测试（standalone MockMvc + 假 sink，不启动 Spring、不连数据库）
 * <p>
 * 分工：
 * <ul>
 *   <li>这里覆盖「控制器的装配与协议」：404 / 400 走统一错误协议、反缓冲响应头、
 *       start → done 的顺序、线程池拒绝时回 busy</li>
 *   <li>事件语义（done / error / ANSWER_EMPTY 的内容）在 {@code RuntimeStreamRunnerTest}</li>
 *   <li>真实 {@code text/event-stream} 与逐帧输出在联调阶段用 curl 验证——
 *       MockMvc 对 SseEmitter 的早期 send 回放时机不可控，不适合断言帧内容</li>
 * </ul>
 */
class RuntimeStreamControllerTest {

    private AgentService agentService;
    private MemoryService memoryService;
    private RuntimeStreamController controller;
    private MockMvc mockMvc;
    private RecordingSink sink;

    @BeforeEach
    void setUp() {
        agentService = mock(AgentService.class);
        memoryService = mock(MemoryService.class);
        when(memoryService.isAccessibleBy(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any())).thenReturn(true);
        TestUsers.loginAsAlice();

        AgentRuntime runtime = (agent, context) -> {
            RuntimeResult result = new RuntimeResult();
            result.setSuccess(true);
            result.setData("# 结论\n\nCPU 95%");
            result.setTraceId(context.getTraceId());
            result.setDuration(10L);
            return result;
        };

        StreamSinkFactory sinkFactory = emitter -> {
            sink = new RecordingSink();
            return sink;
        };
        Executor directExecutor = Runnable::run;
        controller = new RuntimeStreamController(new AgentAccessGuard(agentService),
                new ConversationAccessGuard(memoryService), runtime, new ObjectMapper(),
                new RuntimeStreamProperties(), sinkFactory, directExecutor);

        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @AfterEach
    void tearDown() {
        TestUsers.logout();
    }

    @Test
    void unknownAgent_returns404BeforeStreaming() throws Exception {
        when(agentService.getById(99L)).thenReturn(null);

        mockMvc.perform(post("/api/runtime/stream")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"agentId\":99}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404));
    }

    @Test
    void missingAgentId_returns400() throws Exception {
        mockMvc.perform(post("/api/runtime/stream")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    void stream_sendsStartThenDoneAndAntiBufferHeaders() {
        when(agentService.getById(1L)).thenReturn(agent());
        MockHttpServletResponse response = new MockHttpServletResponse();

        controller.stream(request(1L), response);

        assertEquals(List.of("start", "done"), sink.names, "start 必须先发，让客户端尽早拿到响应头");
        assertEquals("no-cache, no-transform", response.getHeader("Cache-Control"));
        assertEquals("no", response.getHeader("X-Accel-Buffering"), "否则网关会把逐字攒成一整块");
        assertTrue(sink.completed, "执行结束必须关闭连接");
        assertEquals("# 结论\n\nCPU 95%", sink.payload("done").get("data"));
    }

    @Test
    void rejectedByPool_emitsBusyAndCompletes() {
        when(agentService.getById(1L)).thenReturn(agent());
        StreamSinkFactory sinkFactory = emitter -> {
            sink = new RecordingSink();
            return sink;
        };
        Executor rejecting = command -> {
            throw new RejectedExecutionException("队列已满");
        };
        RuntimeStreamController busyController = new RuntimeStreamController(
                new AgentAccessGuard(agentService), new ConversationAccessGuard(memoryService),
                (agent, context) -> new RuntimeResult(), new ObjectMapper(),
                new RuntimeStreamProperties(), sinkFactory, rejecting);

        busyController.stream(request(1L), new MockHttpServletResponse());

        assertEquals(List.of("start", "error"), sink.names);
        assertEquals("BUSY", sink.payload("error").get("code"));
        assertTrue(sink.completed);
    }

    private RuntimeExecuteRequest request(Long agentId) {
        RuntimeExecuteRequest request = new RuntimeExecuteRequest();
        request.setAgentId(agentId);
        request.setUserInput("看看 CPU");
        request.setConversationId("conv-1");
        return request;
    }

    private Agent agent() {
        Agent agent = new Agent();
        agent.setId(1L);
        agent.setName("测试 Agent");
        return agent;
    }

    /**
     * 记录事件名与 payload 的假 sink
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
