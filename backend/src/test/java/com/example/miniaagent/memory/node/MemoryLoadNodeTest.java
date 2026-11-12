package com.example.miniaagent.memory.node;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.agent.domain.ConversationTurn;
import com.example.miniaagent.memory.service.MemoryService;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * MemoryLoadNode 单元测试
 * <p>
 * 覆盖：有 conversationId 时加载窗口、为空时跳过且不查询。
 */
class MemoryLoadNodeTest {

    private MemoryService memoryService;
    private MemoryLoadNode node;
    private AgentContext context;

    @BeforeEach
    void setUp() {
        memoryService = mock(MemoryService.class);
        node = new MemoryLoadNode(memoryService);
        context = new AgentContext();
        context.setConversationId("conv-1");
        context.setUserInput("帮我看看 server-001");
    }

    @Test
    void execute_loadsWindowIntoContext() {
        when(memoryService.loadWindow("conv-1")).thenReturn(List.of(
                new ConversationTurn("user", "上一轮问题"),
                new ConversationTurn("assistant", "上一轮回答")));

        RuntimeResult result = node.execute(new Agent(), context, new RuntimeResult());

        assertEquals(2, context.getConversationHistory().size());
        assertEquals("上一轮问题", context.getConversationHistory().get(0).content());
        verify(memoryService).loadWindow("conv-1");
        assertNull(result.getErrorMessage());
    }

    @Test
    void execute_blankConversationId_skipsWithoutQuery() {
        context.setConversationId("  ");

        node.execute(new Agent(), context, new RuntimeResult());

        verifyNoInteractions(memoryService);
        assertTrue(context.getConversationHistory().isEmpty());
    }
}
