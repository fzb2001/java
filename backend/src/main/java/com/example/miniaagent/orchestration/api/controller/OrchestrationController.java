package com.example.miniaagent.orchestration.api.controller;

import com.example.miniaagent.agent.service.AgentAccessGuard;
import com.example.miniaagent.auth.UserContext;
import com.example.miniaagent.common.response.R;
import com.example.miniaagent.memory.service.ConversationAccessGuard;
import com.example.miniaagent.orchestration.api.dto.ChainExecuteRequest;
import com.example.miniaagent.orchestration.api.vo.ChainResultVO;
import com.example.miniaagent.orchestration.domain.ChainResult;
import com.example.miniaagent.orchestration.service.AgentChainService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 多 Agent 串行协作接口
 * <p>
 * 与 {@code /api/runtime/execute} 的分工：那个是「一个 Agent 执行一次」，
 * 这个是「多个 Agent 依次执行，前一个的输出进入后一个的输入」。
 */
@Slf4j
@RestController
@RequestMapping("/api/orchestration")
@RequiredArgsConstructor
public class OrchestrationController {

    private final AgentChainService agentChainService;
    private final AgentAccessGuard accessGuard;
    private final ConversationAccessGuard conversationGuard;

    /**
     * 触发一次串行协作
     *
     * @param request 协作请求
     * @return 各阶段结果；任一阶段失败时 code=-1，但 data 仍带已执行阶段便于诊断
     */
    @PostMapping("/execute")
    public R<ChainResultVO> execute(@Valid @RequestBody ChainExecuteRequest request) {
        log.info("收到协作请求: agentIds={}, conversationId={}",
                request.getAgentIds(), request.getConversationId());

        // 先整体校验再执行：让第 2 个 Agent 无权访问时，不要先跑完第 1 个才发现
        if (request.getAgentIds() != null) {
            request.getAgentIds().forEach(accessGuard::requireUsable);
        }
        conversationGuard.requireAccessible(request.getConversationId());

        ChainResult result = agentChainService.run(request.getAgentIds(), request.getConversationId(),
                request.getUserInput(), UserContext.requireUserId());
        ChainResultVO vo = ChainResultVO.from(result);

        if (!result.success()) {
            return R.error(-1, result.errorMessage(), vo);
        }
        return R.success(vo);
    }
}
