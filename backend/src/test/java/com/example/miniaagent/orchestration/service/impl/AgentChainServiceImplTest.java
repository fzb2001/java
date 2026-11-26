package com.example.miniaagent.orchestration.service.impl;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.agent.service.AgentService;
import com.example.miniaagent.common.exception.BusinessException;
import com.example.miniaagent.orchestration.domain.ChainResult;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import com.example.miniaagent.runtime.core.AgentRuntime;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 串行协作编排
 * <p>
 * 三个契约：
 * 1. 按给定顺序执行，前一阶段输出进入后一阶段输入
 * 2. 每个阶段各持一份独立的 AgentContext，但共享 chainId
 * 3. 前一阶段失败即中止，后面的阶段不再执行
 */
class AgentChainServiceImplTest {

    private AgentService agentService;
    private RecordingRuntime runtime;
    private AgentChainServiceImpl service;

    @BeforeEach
    void setUp() {
        agentService = mock(AgentService.class);
        runtime = new RecordingRuntime();
        service = new AgentChainServiceImpl(agentService, runtime, new ObjectMapper());
    }

    @Test
    void passesOutputForwardAndIsolatesContexts() {
        when(agentService.getById(1L)).thenReturn(agent(1L, "查询 Agent"));
        when(agentService.getById(2L)).thenReturn(agent(2L, "报告 Agent"));
        runtime.responses.add(success("cpu 71 / mem 88"));
        runtime.responses.add(success("# 报告正文"));

        ChainResult result = service.run(List.of(1L, 2L), "conv-1", "查 server-003", "u1");

        assertTrue(result.success());
        assertEquals(2, result.stages().size());
        assertEquals("查询 Agent", result.stages().get(0).agentName());
        assertEquals("# 报告正文", result.stages().get(1).output());

        assertEquals(2, runtime.contexts.size(), "两个 Agent 各执行一次");
        AgentContext first = runtime.contexts.get(0);
        AgentContext second = runtime.contexts.get(1);

        // 上下文隔离：不同对象、不同 traceId
        assertNotSame(first, second);
        assertNotEquals(first.getTraceId(), second.getTraceId());
        // 但同属一条链、一个会话
        assertEquals(result.chainId(), first.getChainId());
        assertEquals(result.chainId(), second.getChainId());
        assertEquals("conv-1", second.getConversationId());

        // 输入串联：第一阶段拿原始请求，第二阶段拿上游输出
        assertEquals("查 server-003", first.getUserInput());
        assertTrue(second.getUserInput().contains("cpu 71 / mem 88"), "上游输出必须进入下游输入");
        assertTrue(second.getUserInput().contains("查询 Agent"), "下游应知道输出来自哪个 Agent");
        assertTrue(second.getUserInput().contains("查 server-003"), "下游应保留原始请求");

        // agentId 各自正确
        assertEquals(1L, first.getAgentId());
        assertEquals(2L, second.getAgentId());
    }

    @Test
    void stopsAtFirstFailure() {
        when(agentService.getById(1L)).thenReturn(agent(1L, "查询 Agent"));
        when(agentService.getById(2L)).thenReturn(agent(2L, "报告 Agent"));
        runtime.responses.add(failure("tool exploded"));

        ChainResult result = service.run(List.of(1L, 2L), "conv-1", "查一下", null);

        assertFalse(result.success());
        assertEquals(1, result.stages().size(), "失败后不应继续执行后续阶段");
        assertEquals(1, runtime.contexts.size(), "第二个 Agent 不应被调用");
        assertTrue(result.errorMessage().contains("查询 Agent"));
        assertTrue(result.errorMessage().contains("tool exploded"));
    }

    @Test
    void defaultsToFirstTwoAgentsAndFallsBackToChainIdAsConversation() {
        when(agentService.list()).thenReturn(List.of(
                agent(1L, "A"), agent(2L, "B"), agent(3L, "C")));
        runtime.responses.add(success("a-out"));
        runtime.responses.add(success("b-out"));

        ChainResult result = service.run(null, null, "帮我看看", null);

        assertEquals(2, result.stages().size(), "未指定时取前两个");
        assertEquals("A", result.stages().get(0).agentName());
        assertEquals(result.chainId(), runtime.contexts.get(0).getConversationId(),
                "未指定会话时用 chainId 兜底");
    }

    @Test
    void rejectsWhenFewerThanTwoAgents() {
        when(agentService.list()).thenReturn(List.of(agent(1L, "A")));

        BusinessException error = assertThrows(BusinessException.class,
                () -> service.run(null, null, "hi", null));

        assertEquals(400, error.getCode());
        assertTrue(error.getMessage().contains("两个 Agent"));
    }

    @Test
    void unknownAgentReturns404() {
        when(agentService.getById(9L)).thenReturn(null);

        BusinessException error = assertThrows(BusinessException.class,
                () -> service.run(List.of(9L, 8L), "conv-1", "hi", null));

        assertEquals(404, error.getCode());
    }

    @Test
    void blankUserInputIsRejected() {
        BusinessException error = assertThrows(BusinessException.class,
                () -> service.run(List.of(1L, 2L), "conv-1", "  ", null));

        assertEquals(400, error.getCode());
    }

    private Agent agent(Long id, String name) {
        Agent agent = new Agent();
        agent.setId(id);
        agent.setName(name);
        return agent;
    }

    private RuntimeResult success(String data) {
        RuntimeResult result = new RuntimeResult();
        result.setSuccess(true);
        result.setData(data);
        result.setDuration(10L);
        return result;
    }

    private RuntimeResult failure(String message) {
        RuntimeResult result = new RuntimeResult();
        result.setSuccess(false);
        result.setErrorMessage(message);
        result.setDuration(5L);
        return result;
    }

    /**
     * 记录每次执行的上下文，并按队列返回预设结果
     */
    private static class RecordingRuntime implements AgentRuntime {

        private final List<AgentContext> contexts = new ArrayList<>();
        private final Deque<RuntimeResult> responses = new ArrayDeque<>();

        @Override
        public RuntimeResult execute(Agent agent, AgentContext context) {
            contexts.add(context);
            RuntimeResult preset = responses.poll();
            if (preset != null) {
                return preset;
            }
            RuntimeResult fallback = new RuntimeResult();
            fallback.setSuccess(true);
            fallback.setData(agent.getName() + "-done");
            return fallback;
        }
    }
}
