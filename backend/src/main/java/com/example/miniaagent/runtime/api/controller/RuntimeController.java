package com.example.miniaagent.runtime.api.controller;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.agent.service.AgentAccessGuard;
import com.example.miniaagent.auth.UserContext;
import com.example.miniaagent.common.enums.State;
import com.example.miniaagent.common.response.R;
import com.example.miniaagent.memory.service.ConversationAccessGuard;
import com.example.miniaagent.runtime.api.dto.RuntimeExecuteRequest;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import com.example.miniaagent.runtime.core.AgentRuntime;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/**
 * Runtime 控制器
 * <p>
 * 提供 Agent Runtime 的 REST API 接口，是平台核心能力的对外入口。
 * Controller 不负责业务逻辑，仅负责接收请求、调用 Runtime、返回结果。
 */
@Slf4j
@RestController
@RequestMapping("/api/runtime")
@RequiredArgsConstructor
public class RuntimeController {

    private final AgentAccessGuard accessGuard;
    private final ConversationAccessGuard conversationGuard;
    private final AgentRuntime agentRuntime;

    /**
     * 执行 Agent
     * <p>
     * 统一入口，不包含业务逻辑。
     *
     * @param request 执行请求
     * @return 执行结果
     */
    @PostMapping("/execute")
    public R<RuntimeResult> execute(@Valid @RequestBody RuntimeExecuteRequest request) {
        log.info("Received execute request: agentId={}, conversationId={}",
                request.getAgentId(), request.getConversationId());

        Agent agent = accessGuard.requireUsable(request.getAgentId());
        conversationGuard.requireAccessible(request.getConversationId());

        AgentContext context = new AgentContext();
        context.setConversationId(request.getConversationId());
        context.setUserInput(request.getUserInput());
        context.setVariables(request.getVariables());
        context.setState(State.CREATED);
        // 填充运行时元数据（供 Planner / Trace / 权限校验使用）
        context.setAgentId(agent.getId());
        context.setUserId(UserContext.requireUserId());
        context.setTraceId(UUID.randomUUID().toString());
        context.setSource(request.getSource() != null ? request.getSource() : "API");

        RuntimeResult result = agentRuntime.execute(agent, context);

        // 执行失败（Runtime 内部已捕获异常并置 success=false）时，外层协议必须同步失败，
        // 否则前端会在 code=0 下误判为成功，真实失败原因只能靠二次判断 result.success。
        if (Boolean.FALSE.equals(result.getSuccess())) {
            log.warn("Runtime execution failed: conversationId={}, traceId={}, error={}",
                    context.getConversationId(), context.getTraceId(), result.getErrorMessage());
            // 失败时仍回传 RuntimeResult（plan / traceId / 失败步骤），保证前端具备诊断信息
            return R.error(-1, result.getErrorMessage() != null ? result.getErrorMessage() : "执行失败", result);
        }

        return R.success(result);
    }

    /**
     * Runtime 健康检查
     *
     * @return 健康状态
     */
    @GetMapping("/health")
    public R<String> health() {
        log.info("Runtime 健康检查");
        return R.success("ok");
    }
}