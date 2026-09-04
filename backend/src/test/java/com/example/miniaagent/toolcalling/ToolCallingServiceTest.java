package com.example.miniaagent.toolcalling;

import com.example.miniaagent.context.ContextWindow;
import com.example.miniaagent.context.ContextWindowResult;
import com.example.miniaagent.llm.LlmClient;
import com.example.miniaagent.llm.LlmResponse;
import com.example.miniaagent.llm.ToolCall;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * ToolCallingService 单元测试
 * <p>
 * 覆盖：
 * 1. 无需 Tool：LLM 直接返回文本
 * 2. 需要 Tool：LLM 返回 ToolCall → 执行 Tool → 再次 LLM 返回最终回答
 */
class ToolCallingServiceTest {

    private LlmClient llmClient;
    private ToolRegistry toolRegistry;
    private ToolExecutor toolExecutor;
    private ContextWindow contextWindow;
    private ToolCallingService service;

    @BeforeEach
    void setUp() {
        llmClient = mock(LlmClient.class);
        toolRegistry = mock(ToolRegistry.class);
        toolExecutor = mock(ToolExecutor.class);
        contextWindow = mock(ContextWindow.class);
        service = new ToolCallingService(llmClient, toolRegistry, toolExecutor, contextWindow, new ObjectMapper());

        when(contextWindow.build(any())).thenReturn(new ContextWindowResult("sys", null, List.of(), "user-input"));
        when(toolRegistry.getDefinitions()).thenReturn(List.of(definition()));
    }

    private ToolDefinition definition() {
        ToolDefinition def = new ToolDefinition();
        def.setCode("get_device_status");
        def.setName("Get Device Status");
        def.setType(ToolType.QUERY);
        def.setDescription("查询设备状态");
        def.setInputSchema("{\"type\":\"object\",\"properties\":{\"deviceId\":{\"type\":\"string\"}}}");
        return def;
    }

    @Test
    void chat_withoutToolCall_returnsContentDirectly() {
        when(llmClient.chat(any(), anyList(), anyList())).thenReturn(new LlmResponse("你好，有什么可以帮你", List.of()));

        LlmResponse response = service.chat(null, "c1", "sys", "你好");

        assertEquals("你好，有什么可以帮你", response.content());
        verify(toolExecutor, never()).execute(any());
    }

    @Test
    void chat_withToolCall_executesToolAndReturnsFinalAnswer() {
        // 第一次调用返回 Tool Call，第二次返回最终回答
        when(llmClient.chat(any(), anyList(), anyList()))
                .thenReturn(new LlmResponse(null,
                        List.of(new ToolCall("call_1", "get_device_status", "{\"deviceId\":\"CHILLER-001\"}"))))
                .thenReturn(new LlmResponse("CHILLER-001 正在运行，负载 78.5%", List.of()));
        when(toolExecutor.execute(any()))
                .thenReturn(ToolResult.success(Map.of("deviceId", "CHILLER-001", "status", "RUNNING", "load", 78.5)));

        LlmResponse response = service.chat(null, "c1", "sys", "查一下 CHILLER-001");

        assertEquals("CHILLER-001 正在运行，负载 78.5%", response.content());
        verify(toolExecutor).execute(any());
    }

    @Test
    void chat_withToolCallFailure_stillReturnsFinalAnswer() {
        when(llmClient.chat(any(), anyList(), anyList()))
                .thenReturn(new LlmResponse(null,
                        List.of(new ToolCall("call_1", "get_device_status", "{\"deviceId\":\"UNKNOWN\"}"))))
                .thenReturn(new LlmResponse("未找到该设备", List.of()));
        when(toolExecutor.execute(any())).thenReturn(ToolResult.failed("Device UNKNOWN not found"));

        LlmResponse response = service.chat(null, "c1", "sys", "查一下 UNKNOWN");

        assertEquals("未找到该设备", response.content());
        verify(toolExecutor).execute(any());
    }
}
