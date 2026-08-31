package com.example.miniaagent.runtime.api.controller;

import com.example.miniaagent.common.response.R;
import com.example.miniaagent.common.enums.State;
import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.agent.service.AgentService;
import com.example.miniaagent.runtime.api.dto.RuntimeExecuteRequest;
import com.example.miniaagent.runtime.core.AgentRuntime;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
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

    private final AgentService agentService;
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
    public R<RuntimeResult> execute(@RequestBody RuntimeExecuteRequest request) {
        log.info("Received execute request: agentId={}, conversationId={}",
                request.getAgentId(), request.getConversationId());

        Agent agent = agentService.getById(request.getAgentId());
        if (agent == null) {
            return R.error("Agent 不存在");
        }

        AgentContext context = new AgentContext();
        context.setConversationId(request.getConversationId());
        context.setUserInput(request.getUserInput());
        context.setVariables(request.getVariables());
        context.setState(State.CREATED);
        // 填充运行时元数据（供 Planner / Trace / 权限校验使用）
        context.setAgentId(agent.getId());
        context.setUserId(request.getUserId());
        context.setTraceId(UUID.randomUUID().toString());
        context.setSource(request.getSource() != null ? request.getSource() : "API");

        RuntimeResult result = agentRuntime.execute(agent, context);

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