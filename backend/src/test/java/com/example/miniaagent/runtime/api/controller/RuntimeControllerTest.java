package com.example.miniaagent.runtime.api.controller;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.service.AgentAccessGuard;
import com.example.miniaagent.agent.service.AgentService;
import com.example.miniaagent.common.exception.BusinessException;
import com.example.miniaagent.common.exception.GlobalExceptionHandler;
import com.example.miniaagent.common.response.R;
import com.example.miniaagent.memory.service.ConversationAccessGuard;
import com.example.miniaagent.memory.service.MemoryService;
import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.model.PlanStatus;
import com.example.miniaagent.runtime.api.dto.RuntimeExecuteRequest;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import com.example.miniaagent.runtime.core.AgentRuntime;
import com.example.miniaagent.runtime.support.RealRuntimeFixture;
import com.example.miniaagent.support.TestUsers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * RuntimeController 单元测试
 * <p>
 * 覆盖错误协议：执行失败 code != 0 且回传执行详情、Agent 不存在走 HTTP 404、入参校验。
 */
class RuntimeControllerTest {

    private AgentService agentService;
    private AgentRuntime agentRuntime;
    private MemoryService memoryService;
    private RuntimeController controller;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        agentService = mock(AgentService.class);
        agentRuntime = mock(AgentRuntime.class);
        memoryService = mock(MemoryService.class);
        controller = new RuntimeController(new AgentAccessGuard(agentService),
                new ConversationAccessGuard(memoryService), agentRuntime);
        // 会话存在且属于当前用户；未单独声明的用例按可访问处理
        when(memoryService.isAccessibleBy(any(), any())).thenReturn(true);
        TestUsers.loginAsAlice();

        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();

        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setValidator(validator)
                .build();
    }

    @AfterEach
    void tearDown() {
        TestUsers.logout();
    }

    @Test
    void failedExecution_returnsNonZeroCodeWithDetails() {
        when(agentService.getById(1L)).thenReturn(agent());
        RuntimeResult failed = new RuntimeResult();
        failed.setSuccess(false);
        failed.setErrorMessage("No executable tool for action: NONEXISTENT_TOOL");
        failed.setAgentId(1L);
        failed.setTraceId("trace-1");
        ExecutionPlan plan = new ExecutionPlan();
        plan.setPlanId("plan-1");
        plan.setStatus(PlanStatus.FAILED);
        failed.setPlan(plan);
        when(agentRuntime.execute(any(), any())).thenReturn(failed);

        R<RuntimeResult> response = controller.execute(request());

        assertEquals(-1, response.getCode(), "执行失败时 R.code 必须非 0");
        assertEquals("No executable tool for action: NONEXISTENT_TOOL", response.getMsg());
        // 失败时仍要回传执行详情，避免 plan / traceId / 失败步骤丢失
        assertNotNull(response.getData(), "失败响应必须携带 RuntimeResult");
        assertEquals(PlanStatus.FAILED, response.getData().getPlan().getStatus());
        assertEquals("trace-1", response.getData().getTraceId());
    }

    @Test
    void successfulExecution_returnsZeroCode() {
        when(agentService.getById(1L)).thenReturn(agent());
        RuntimeResult success = new RuntimeResult();
        success.setSuccess(true);
        success.setAgentId(1L);
        when(agentRuntime.execute(any(), any())).thenReturn(success);

        R<RuntimeResult> response = controller.execute(request());

        assertEquals(0, response.getCode());
        assertNotNull(response.getData());
        assertEquals(1L, response.getData().getAgentId());
    }

    @Test
    void agentNotFound_throws404BusinessException() {
        when(agentService.getById(1L)).thenReturn(null);

        BusinessException e = assertThrows(BusinessException.class, () -> controller.execute(request()));

        assertEquals(404, e.getHttpStatus(), "Agent 不存在应与 AgentController 一致返回 HTTP 404");
        assertEquals(404, e.getCode());
        assertEquals("Agent 不存在", e.getMessage());
    }

    @Test
    void otherUsersPrivateAgent_isRejectedBeforeExecution() {
        Agent others = agent();
        others.setOwnerId(TestUsers.BOB.id());
        when(agentService.getById(1L)).thenReturn(others);

        BusinessException e = assertThrows(BusinessException.class, () -> controller.execute(request()));

        assertEquals(404, e.getHttpStatus());
        verify(agentRuntime, never()).execute(any(), any());
    }

    @Test
    void conversationOwnedByOthers_isRejected() {
        when(agentService.getById(1L)).thenReturn(agent());
        when(memoryService.isAccessibleBy("conv-1", String.valueOf(TestUsers.ALICE.id())))
                .thenReturn(false);

        BusinessException e = assertThrows(BusinessException.class, () -> controller.execute(request()));

        assertEquals(404, e.getHttpStatus());
        assertEquals("会话不存在", e.getMessage());
        // 关键点：不能先跑起来再发现会话不可访问——历史已经泄露给模型了
        verify(agentRuntime, never()).execute(any(), any());
    }

    @Test
    void missingAgentId_returnsBadRequest() throws Exception {
        mockMvc.perform(post("/api/runtime/execute")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userInput\":\"分析服务器CPU异常\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.msg").value("agentId 不能为空"));
    }

    @Test
    void failedExecution_endToEnd_returnsFailureProtocol() {
        // 回归：真实 Runtime 链路（空 ToolRegistry 触发 Fail-Fast）必须在 Controller 层体现失败
        AgentRuntime realRuntime = new RealRuntimeFixture().runtime();
        RuntimeController realController = new RuntimeController(new AgentAccessGuard(agentService),
                new ConversationAccessGuard(memoryService), realRuntime);
        when(agentService.getById(1L)).thenReturn(agent());

        R<RuntimeResult> response = realController.execute(request());

        assertTrue(response.getCode() != 0, "真实失败链路必须返回非 0 code");
        assertNotNull(response.getData(), "失败响应必须携带 plan / traceId");
        assertEquals(PlanStatus.FAILED, response.getData().getPlan().getStatus());
    }

    private Agent agent() {
        Agent agent = new Agent();
        agent.setId(1L);
        agent.setName("TestAgent");
        return agent;
    }

    private RuntimeExecuteRequest request() {
        RuntimeExecuteRequest request = new RuntimeExecuteRequest();
        request.setAgentId(1L);
        request.setConversationId("conv-1");
        request.setUserInput("分析服务器CPU异常");
        return request;
    }
}
