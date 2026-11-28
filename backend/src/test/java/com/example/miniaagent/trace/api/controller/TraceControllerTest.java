package com.example.miniaagent.trace.api.controller;

import com.example.miniaagent.common.exception.GlobalExceptionHandler;
import com.example.miniaagent.support.TestUsers;
import com.example.miniaagent.trace.domain.ExecutionStep;
import com.example.miniaagent.trace.domain.ExecutionTrace;
import com.example.miniaagent.trace.domain.TraceDetail;
import com.example.miniaagent.trace.service.TraceService;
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
import java.util.Optional;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 轨迹查询接口
 * <p>
 * 覆盖：详情字段与步骤顺序、不存在返回 404、列表 limit 透传、空 conversationId 返回 400。
 */
class TraceControllerTest {

    private TraceService traceService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        traceService = mock(TraceService.class);
        TraceController controller = new TraceController(traceService);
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

    @Test
    void get_returnsTraceWithSteps() throws Exception {
        when(traceService.find("trace-1")).thenReturn(Optional.of(detail()));

        mockMvc.perform(get("/api/traces/trace-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.traceId").value("trace-1"))
                .andExpect(jsonPath("$.data.status").value("finished"))
                .andExpect(jsonPath("$.data.stepCount").value(1))
                .andExpect(jsonPath("$.data.steps.length()").value(1))
                .andExpect(jsonPath("$.data.steps[0].action").value("QUERY_METRIC"))
                .andExpect(jsonPath("$.data.steps[0].toolName").value("QueryMetricTool"))
                .andExpect(jsonPath("$.data.createTime").value("2026-11-18T21:30:00"));
    }

    @Test
    void get_missing_returns404() throws Exception {
        when(traceService.find("nope")).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/traces/nope"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404));
    }

    @Test
    void list_passesLimitAndMapsSummary() throws Exception {
        String scope = String.valueOf(TestUsers.ALICE.id());
        when(traceService.listByConversation("conv-1", scope, 5)).thenReturn(List.of(trace()));

        mockMvc.perform(get("/api/traces").param("conversationId", "conv-1").param("limit", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].traceId").value("trace-1"))
                // 列表不带步骤与用户输入
                .andExpect(jsonPath("$.data[0].steps").doesNotExist());

        // 归属条件必须透传到服务层：只在 Controller 过滤会让分页结果偏少
        verify(traceService).listByConversation("conv-1", scope, 5);
    }

    @Test
    void list_blankConversationId_returns400() throws Exception {
        mockMvc.perform(get("/api/traces").param("conversationId", " "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    /**
     * 多 Agent 协作场景按链查询：一个 chainId 下有多条 trace
     */
    @Test
    void list_byChainId_returnsTracesInOrder() throws Exception {
        String scope = String.valueOf(TestUsers.ALICE.id());
        when(traceService.listByChain("chain-1", scope, 20)).thenReturn(List.of(trace()));

        mockMvc.perform(get("/api/traces").param("chainId", "chain-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].traceId").value("trace-1"));

        verify(traceService).listByChain("chain-1", scope, 20);
    }

    @Test
    void get_otherUsersTrace_returns404() throws Exception {
        ExecutionTrace others = trace();
        others.setUserId(String.valueOf(TestUsers.BOB.id()));
        when(traceService.find("trace-1")).thenReturn(Optional.of(new TraceDetail(others, List.of())));

        mockMvc.perform(get("/api/traces/trace-1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404));
    }

    @Test
    void get_adminCanReadAnyTrace() throws Exception {
        TestUsers.loginAs(TestUsers.ADMIN);
        ExecutionTrace others = trace();
        others.setUserId(String.valueOf(TestUsers.BOB.id()));
        when(traceService.find("trace-1")).thenReturn(Optional.of(new TraceDetail(others, List.of())));

        mockMvc.perform(get("/api/traces/trace-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.traceId").value("trace-1"));
    }

    @AfterEach
    void tearDown() {
        TestUsers.logout();
    }

    private TraceDetail detail() {        ExecutionStep step = new ExecutionStep();
        step.setStepIndex(0);
        step.setStepId("s1");
        step.setAction("QUERY_METRIC");
        step.setToolName("QueryMetricTool");
        step.setSuccess(true);
        step.setInputJson("{\"serverId\":\"server-003\"}");
        return new TraceDetail(trace(), List.of(step));
    }

    private ExecutionTrace trace() {
        ExecutionTrace trace = new ExecutionTrace();
        trace.setTraceId("trace-1");
        trace.setConversationId("conv-1");
        // 归属与 TestUsers.ALICE 一致，否则详情接口会按越权返回 404
        trace.setUserId(String.valueOf(TestUsers.ALICE.id()));
        trace.setStatus("finished");
        trace.setSuccess(true);
        trace.setStepCount(1);
        trace.setDurationMs(1860L);
        trace.setCreateTime(LocalDateTime.of(2026, 11, 18, 21, 30, 0));
        return trace;
    }
}
