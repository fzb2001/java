package com.example.miniaagent.memory.api.controller;

import com.example.miniaagent.common.exception.GlobalExceptionHandler;
import com.example.miniaagent.memory.domain.ChatMessage;
import com.example.miniaagent.memory.service.MemoryService;
import com.example.miniaagent.support.TestUsers;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * ConversationController 单元测试
 * <p>
 * 覆盖：消息按正序返回、VO 字段与时间契约、limit 透传、空会话返回空列表。
 */
class ConversationControllerTest {

    private MemoryService memoryService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        memoryService = mock(MemoryService.class);
        // 默认会话可访问；越权用例单独覆盖
        when(memoryService.isAccessibleBy(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any())).thenReturn(true);
        ConversationController controller = new ConversationController(memoryService);
        TestUsers.loginAsAlice();

        ObjectMapper objectMapper = Jackson2ObjectMapperBuilder.json()
                .modules(new JavaTimeModule())
                .featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .build();

        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .build();
    }

    @AfterEach
    void tearDown() {
        TestUsers.logout();
    }

    @Test
    void listMessages_conversationOwnedByOthers_returns404() throws Exception {
        when(memoryService.isAccessibleBy("conv-x", String.valueOf(TestUsers.ALICE.id())))
                .thenReturn(false);

        mockMvc.perform(get("/api/conversations/conv-x/messages"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404))
                .andExpect(jsonPath("$.msg").value("会话不存在"));
    }

    @Test
    void listMessages_returnsMessagesInOrder() throws Exception {
        when(memoryService.listMessages("conv-1", 50)).thenReturn(List.of(
                message(5L, "user", "检查 server-003 的内存", "trace-a"),
                message(6L, "assistant", "内存 88%，WARNING", "trace-a")));

        mockMvc.perform(get("/api/conversations/conv-1/messages"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].id").value(5))
                .andExpect(jsonPath("$.data[0].role").value("user"))
                .andExpect(jsonPath("$.data[0].content").value("检查 server-003 的内存"))
                .andExpect(jsonPath("$.data[0].traceId").value("trace-a"))
                // 契约守护：时间以 ISO-8601 返回
                .andExpect(jsonPath("$.data[1].createTime").value("2026-11-12T21:40:27"));
    }

    /**
     * content 是这一轮的结论，必须完整返回；截断会让前端无法直接展示
     */
    @Test
    void listMessages_returnsFullContent() throws Exception {
        StringBuilder report = new StringBuilder("========== 服务器指标分析报告 ==========");
        for (int i = 0; i < 20; i++) {
            report.append("\n明细行 ").append(i);
        }
        when(memoryService.listMessages("conv-1", 50)).thenReturn(List.of(
                message(7L, "assistant", report.toString(), "trace-b")));

        mockMvc.perform(get("/api/conversations/conv-1/messages"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].content").value(report.toString()));
    }

    @Test
    void listMessages_noLimitParam_usesDefault50() throws Exception {
        when(memoryService.listMessages("conv-1", 50)).thenReturn(List.of());

        mockMvc.perform(get("/api/conversations/conv-1/messages"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));

        verify(memoryService).listMessages("conv-1", 50);
    }

    @Test
    void listMessages_customLimit_isPassedThrough() throws Exception {
        when(memoryService.listMessages("conv-1", 10)).thenReturn(List.of());

        mockMvc.perform(get("/api/conversations/conv-1/messages").param("limit", "10"))
                .andExpect(status().isOk());

        verify(memoryService).listMessages("conv-1", 10);
    }

    private ChatMessage message(Long id, String role, String content, String traceId) {
        ChatMessage message = new ChatMessage();
        message.setId(id);
        message.setConversationId("conv-1");
        message.setRole(role);
        message.setContent(content);
        message.setTraceId(traceId);
        message.setCreateTime(LocalDateTime.of(2026, 11, 12, 21, 40, 27));
        return message;
    }
}
