package com.example.miniaagent.memory.node;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.memory.service.MemoryService;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * MemoryPersistNode 单元测试
 * <p>
 * 覆盖：成功落 user/assistant、失败记录错误、非字符串结果序列化、
 * 无 conversationId 跳过、落库异常不影响主流程。
 */
class MemoryPersistNodeTest {

    private MemoryService memoryService;
    private MemoryPersistNode node;
    private AgentContext context;

    @BeforeEach
    void setUp() {
        memoryService = mock(MemoryService.class);
        node = new MemoryPersistNode(memoryService, new ObjectMapper());
        context = new AgentContext();
        context.setConversationId("conv-1");
        context.setAgentId(1L);
        context.setUserId("u-001");
        context.setUserInput("帮我看看 server-001");
        context.setTraceId("trace-a");
    }

    @Test
    void execute_success_persistsUserAndAssistant() {
        RuntimeResult result = new RuntimeResult();
        result.setSuccess(true);
        result.setData("CPU 95%，建议扩容");
        result.setTraceId("trace-a");

        node.execute(new Agent(), context, result);

        verify(memoryService).appendUserMessage("conv-1", 1L, "u-001", "帮我看看 server-001", "trace-a");
        verify(memoryService).appendAssistantMessage("conv-1", 1L, "u-001", "CPU 95%，建议扩容", "trace-a");
    }

    @Test
    void execute_failure_persistsErrorAsAssistantContent() {
        RuntimeResult result = new RuntimeResult();
        result.setSuccess(false);
        result.setErrorMessage("工具超时");
        result.setTraceId("trace-b");

        node.execute(new Agent(), context, result);

        verify(memoryService).appendAssistantMessage(eq("conv-1"), eq(1L), eq("u-001"),
                eq("执行失败：工具超时"), eq("trace-b"));
    }

    @Test
    void execute_nonStringData_serializesToJson() {
        RuntimeResult result = new RuntimeResult();
        result.setSuccess(true);
        result.setData(Map.of("cpu", 95, "status", "CRITICAL"));

        node.execute(new Agent(), context, result);

        verify(memoryService).appendAssistantMessage(eq("conv-1"), eq(1L), eq("u-001"),
                org.mockito.ArgumentMatchers.contains("CRITICAL"), eq("trace-a"));
    }

    @Test
    void execute_blankConversationId_skips() {
        context.setConversationId("");

        node.execute(new Agent(), context, new RuntimeResult());

        verifyNoInteractions(memoryService);
    }

    @Test
    void execute_persistThrows_doesNotBreakMainFlow() {
        doThrow(new RuntimeException("db down"))
                .when(memoryService).appendUserMessage(any(), any(), any(), any(), any());
        RuntimeResult result = new RuntimeResult();
        result.setSuccess(true);
        result.setData("ok");

        assertDoesNotThrow(() -> node.execute(new Agent(), context, result));
        assertTrue(Boolean.TRUE.equals(result.getSuccess()), "记忆失败不应改变执行结果");
    }
}
