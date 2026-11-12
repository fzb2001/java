package com.example.miniaagent.memory.node;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.agent.domain.ConversationTurn;
import com.example.miniaagent.memory.service.MemoryService;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import com.example.miniaagent.runtime.pipeline.PipelineNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 记忆加载节点
 * <p>
 * Pipeline 的第一个节点（@Order(0)），在 Planner 之前把会话最近 N 条消息
 * 写入 {@link AgentContext#getConversationHistory()}，供 Planner 组装提示词。
 * <p>
 * 只读取，不写入数据库；conversationId 为空时直接跳过，
 * 保证不带会话的调用（如测试、内部任务）行为与改造前一致。
 * <p>
 * 符合 AP-007: 一个 Node 只负责一种能力
 * 符合 AP-008: Node 之间禁止直接调用，只通过 AgentContext 共享数据
 */
@Slf4j
@Component
@Order(0)
@RequiredArgsConstructor
public class MemoryLoadNode implements PipelineNode {

    private final MemoryService memoryService;

    @Override
    public RuntimeResult execute(Agent agent, AgentContext context, RuntimeResult result) {
        String conversationId = context.getConversationId();
        if (!StringUtils.hasText(conversationId)) {
            log.debug("无 conversationId，跳过记忆加载");
            return result;
        }

        List<ConversationTurn> window = memoryService.loadWindow(conversationId);
        context.setConversationHistory(window);
        log.info("记忆加载完成: conversationId={}, 历史消息={} 条", conversationId, window.size());
        return result;
    }

    @Override
    public String getName() {
        return "MemoryLoadNode";
    }
}
