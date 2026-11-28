package com.example.miniaagent.agent.api.controller;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.service.AgentAccessGuard;
import com.example.miniaagent.agent.service.AgentService;
import com.example.miniaagent.common.exception.GlobalExceptionHandler;
import com.example.miniaagent.support.TestUsers;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * AgentController 单元测试
 * <p>
 * 覆盖：DTO 校验、VO 返回、404 语义、以及登录体系接入后的归属行为——
 * 创建时强制写入 ownerId、列表只返回可见范围、他人私有 Agent 一律 404。
 */
class AgentControllerTest {

    private AgentService agentService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        agentService = mock(AgentService.class);
        AgentController controller = new AgentController(agentService, new AgentAccessGuard(agentService));

        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();

        // 与线上一致的时间序列化契约：ISO-8601 字符串而非时间戳数组
        ObjectMapper objectMapper = Jackson2ObjectMapperBuilder.json()
                .modules(new JavaTimeModule())
                .featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .build();

        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setValidator(validator)
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .build();

        TestUsers.loginAsAlice();
    }

    @AfterEach
    void tearDown() {
        TestUsers.logout();
    }

    @Test
    void create_blankName_returnsValidationError() throws Exception {
        mockMvc.perform(post("/api/agent")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.msg").value("Agent 名称不能为空"));
    }

    @Test
    void create_malformedJson_returnsBadRequest() throws Exception {
        mockMvc.perform(post("/api/agent")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.msg").value("请求体格式错误"));
    }

    @Test
    void create_validRequest_returnsAgentVOAndBindsOwner() throws Exception {
        Agent created = new Agent();
        created.setId(1L);
        created.setName("服务器监控Agent");
        created.setOwnerId(TestUsers.ALICE.id());
        created.setCreateTime(LocalDateTime.of(2026, 11, 5, 10, 0, 0));
        created.setUpdateTime(LocalDateTime.of(2026, 11, 5, 10, 0, 0));
        when(agentService.create(any(Agent.class))).thenReturn(created);

        mockMvc.perform(post("/api/agent")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"服务器监控Agent\",\"description\":\"监控告警\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").value(1))
                .andExpect(jsonPath("$.data.name").value("服务器监控Agent"))
                // 契约守护：时间字段以 ISO-8601 字符串返回，与前端 types 声明一致
                .andExpect(jsonPath("$.data.createTime").value("2026-11-05T10:00:00"))
                .andExpect(jsonPath("$.data.updateTime").value("2026-11-05T10:00:00"))
                // VO 只暴露业务字段，不泄露实体持久化细节
                .andExpect(jsonPath("$.data.tableName").doesNotExist());

        // 归属只能来自令牌，不能被请求体覆盖
        ArgumentCaptor<Agent> captor = ArgumentCaptor.forClass(Agent.class);
        verify(agentService).create(captor.capture());
        assertEquals(TestUsers.ALICE.id(), captor.getValue().getOwnerId(),
                "创建时必须把 ownerId 写成当前登录用户，否则数据会成为无主状态");
    }

    @Test
    void getById_notFound_returnsHttp404() throws Exception {
        when(agentService.getById(99L)).thenReturn(null);

        mockMvc.perform(get("/api/agent/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404))
                .andExpect(jsonPath("$.msg").value("Agent 不存在"));
    }

    @Test
    void getById_otherUsersPrivateAgent_returns404NotForbidden() throws Exception {
        Agent others = agent(7L, 2L);
        when(agentService.getById(7L)).thenReturn(others);

        mockMvc.perform(get("/api/agent/7"))
                // 404 而不是 403：不确认「这个 ID 确实存在」
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404));
    }

    @Test
    void getById_platformAgent_isUsableByEveryone() throws Exception {
        when(agentService.getById(5L)).thenReturn(agent(5L, null));

        mockMvc.perform(get("/api/agent/5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(5));
    }

    @Test
    void list_normalUser_queriesVisibleScopeOnly() throws Exception {
        when(agentService.listVisibleTo(TestUsers.ALICE.id()))
                .thenReturn(List.of(agent(1L, TestUsers.ALICE.id()), agent(5L, null)));

        mockMvc.perform(get("/api/agent"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2));

        verify(agentService).listVisibleTo(TestUsers.ALICE.id());
        verify(agentService, never()).list();
    }

    @Test
    void list_admin_seesAllAgents() throws Exception {
        TestUsers.loginAs(TestUsers.ADMIN);
        when(agentService.list()).thenReturn(List.of(agent(1L, 2L), agent(2L, 3L)));

        mockMvc.perform(get("/api/agent"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2));

        verify(agentService).list();
    }

    @Test
    void delete_platformAgentAsNormalUser_returns403() throws Exception {
        when(agentService.getById(5L)).thenReturn(agent(5L, null));

        mockMvc.perform(delete("/api/agent/5"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.msg").value("平台内置 Agent 仅管理员可修改"));

        verify(agentService, never()).deleteById(5L);
    }

    @Test
    void delete_notFound_returnsHttp404() throws Exception {
        when(agentService.getById(99L)).thenReturn(null);

        mockMvc.perform(delete("/api/agent/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404))
                .andExpect(jsonPath("$.msg").value("Agent 不存在"));
    }

    @Test
    void update_blankName_returnsValidationError() throws Exception {
        mockMvc.perform(put("/api/agent/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.msg").value("Agent 名称不能为空"));
    }

    private Agent agent(Long id, Long ownerId) {
        Agent agent = new Agent();
        agent.setId(id);
        agent.setOwnerId(ownerId);
        agent.setName("agent-" + id);
        return agent;
    }
}
