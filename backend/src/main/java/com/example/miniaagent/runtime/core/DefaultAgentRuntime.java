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
 * Lifecycle.start() → Lifecycle.execute() → Lifecycle.finish() / Lifecycle.failed()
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
        result.setStartTime(System.currentTimeMillis());

        try {
            result = lifecycle.start(agent, context, result);
            result = lifecycle.execute(agent, context, result);
            result = lifecycle.finish(agent, context, result);
        } catch (Exception e) {
            result = lifecycle.failed(agent, context, result, e);
        }

        result.setEndTime(System.currentTimeMillis());
        result.setDuration(result.getEndTime() - result.getStartTime());

        log.info("========== Runtime Finished ==========");
        log.info("Duration: {}ms", result.getDuration());

        return result;
    }
}