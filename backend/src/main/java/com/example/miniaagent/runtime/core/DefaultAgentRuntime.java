package com.example.miniaagent.runtime.core;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import com.example.miniaagent.runtime.core.lifecycle.RuntimeLifecycle;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Agent Runtime 实现类
 * <p>
 * 整个 Runtime 的总调度器，负责管理执行生命周期。
 * 不再直接调用 Pipeline，而是通过 Lifecycle 管理执行流程。
 * <p>
 * 执行流程：
 * Lifecycle.start() → Lifecycle.execute() → 按 result.success 走 Lifecycle.finish() / Lifecycle.failed()
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DefaultAgentRuntime implements AgentRuntime {

    private final RuntimeLifecycle lifecycle;

    @Override
    public RuntimeResult execute(Agent agent, AgentContext context) {
        log.info("========== Runtime Started ==========");
        log.info("Agent: {}", agent.getName());
        log.info("ConversationId: {}", context.getConversationId());

        RuntimeResult result = new RuntimeResult();
        result.setAgentId(agent.getId());
        result.setConversationId(context.getConversationId());
        result.setTraceId(context.getTraceId());
        result.setStartTime(System.currentTimeMillis());

        try {
            result = lifecycle.start(agent, context, result);
            result = lifecycle.execute(agent, context, result);

            // Pipeline 计划模式 Fail-Fast 时不抛异常，而是把 result.success 置为 false 后返回。
            // 此处必须按失败分支收尾，否则 finish() 会把失败覆盖成成功，四套状态互相矛盾。
            if (Boolean.FALSE.equals(result.getSuccess())) {
                Exception cause = new IllegalStateException(
                        result.getErrorMessage() != null ? result.getErrorMessage() : "Pipeline 执行失败");
                result = lifecycle.failed(agent, context, result, cause);
            } else {
                result = lifecycle.finish(agent, context, result);
            }
        } catch (Exception e) {
            result = lifecycle.failed(agent, context, result, e);
        }

        result.setEndTime(System.currentTimeMillis());
        result.setDuration(result.getEndTime() - result.getStartTime());

        log.info("========== Runtime 执行结束 ==========");
        log.info("Duration: {}ms", result.getDuration());

        return result;
    }
}