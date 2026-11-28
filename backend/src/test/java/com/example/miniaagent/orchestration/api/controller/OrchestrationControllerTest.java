package com.example.miniaagent.orchestration.api.controller;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.service.AgentAccessGuard;
import com.example.miniaagent.agent.service.AgentService;
import com.example.miniaagent.common.exception.GlobalExceptionHandler;
import com.example.miniaagent.memory.service.ConversationAccessGuard;
import com.example.miniaagent.memory.service.MemoryService;
import com.example.miniaagent.orchestration.domain.ChainResult;
import com.example.miniaagent.orchestration.domain.ChainStage;
import com.example.miniaagent.orchestration.service.AgentChainService;
import com.example.miniaagent.support.TestUsers;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 串行协作接口
 * <p>
 * 覆盖：成功返回各阶段、失败时 code=-1 但仍回传已执行阶段、缺少 userInput 时 400。
 */
class OrchestrationControllerTest {

    private AgentChainService chainService;
    private AgentService agentService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        chainService = mock(AgentChainService.class);
        agentService = mock(AgentService.class);
        MemoryService memoryService = mock(MemoryService.class);
        when(memoryService.isAccessibleBy(any(), any())).thenReturn(true);

        OrchestrationController controller = new OrchestrationController(chainService,
                new AgentAccessGuard(agentService), new ConversationAccessGuard(memoryService));

        // 两个平台内置 Agent：协作入口会先逐个校验可见性
        when(agentService.getById(1L)).thenReturn(platformAgent(1L));
        when(agentService.getById(2L)).thenReturn(platformAgent(2L));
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
    void execute_returnsStages() throws Exception {
        when(chainService.run(eq(List.of(1L, 2L)), eq("conv-1"), eq("查 server-003"), any()))
                .thenReturn(new ChainResult("chain-1", true, null, 120L, List.of(
                        stage(0, 1L, "查询 Agent", "trace-a", "cpu 71"),
                        stage(1, 2L, "报告 Agent", "trace-b", "# 报告"))));

        mockMvc.perform(post("/api/orchestration/execute")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"agentIds\":[1,2],\"conversationId\":\"conv-1\",\"userInput\":\"查 server-003\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.chainId").value("chain-1"))
                .andExpect(jsonPath("$.data.stages.length()").value(2))
                .andExpect(jsonPath("$.data.stages[0].agentName").value("查询 Agent"))
                .andExpect(jsonPath("$.data.stages[1].traceId").value("trace-b"));
    }

    /**
     * 阶段失败仍要回传 data：否则前端只知道「失败了」，看不到失败在第几步
     */
    @Test
    void execute_failure_keepsPartialStages() throws Exception {
        when(chainService.run(anyList(), any(), any(), any()))
                .thenReturn(new ChainResult("chain-2", false, "阶段 1（查询 Agent）失败：boom", 40L,
                        List.of(stage(0, 1L, "查询 Agent", "trace-a", null))));

        mockMvc.perform(post("/api/orchestration/execute")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"agentIds\":[1,2],\"userInput\":\"查一下\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(-1))
                .andExpect(jsonPath("$.data.stages.length()").value(1))
                .andExpect(jsonPath("$.data.stages[0].success").value(false));
    }

    @Test
    void execute_missingUserInput_returns400() throws Exception {
        mockMvc.perform(post("/api/orchestration/execute")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"agentIds\":[1,2]}"))
                .andExpect(status().isBadRequest());
    }

    private ChainStage stage(int index, Long agentId, String name, String traceId, String output) {
        return new ChainStage(index, agentId, name, traceId, output != null, output, null, 10L);
    }

    private Agent platformAgent(Long id) {
        Agent agent = new Agent();
        agent.setId(id);
        agent.setName("agent-" + id);
        return agent;
    }

    @AfterEach
    void tearDown() {
        TestUsers.logout();
    }
}
