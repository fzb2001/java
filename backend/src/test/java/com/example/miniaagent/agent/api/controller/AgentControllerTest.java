package com.example.miniaagent.agent.api.controller;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.service.AgentService;
import com.example.miniaagent.common.exception.BusinessException;
import com.example.miniaagent.common.exception.GlobalExceptionHandler;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

import java.time.LocalDateTime;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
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
 * 覆盖 P1-2：DTO 参数校验、VO 返回、未找到返回 404 语义；
 * 覆盖 P2-3：异常按语义返回对应 HTTP 状态码。
 */
class AgentControllerTest {

    private AgentService agentService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        agentService = mock(AgentService.class);
        AgentController controller = new AgentController(agentService);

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
    void create_validRequest_returnsAgentVO() throws Exception {
        Agent created = new Agent();
        created.setId(1L);
        created.setName("服务器监控Agent");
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
    void delete_notFound_returnsHttp404() throws Exception {
        doThrow(new BusinessException(404, "Agent 不存在")).when(agentService).deleteById(99L);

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
}
