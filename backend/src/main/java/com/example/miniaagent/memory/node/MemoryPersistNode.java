package com.example.miniaagent.memory.node;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.memory.service.MemoryService;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import com.example.miniaagent.runtime.pipeline.PipelineNode;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 记忆持久化节点
 * <p>
 * Pipeline 的最后一个节点（@Order(4)），在执行完成、作答完成后把本轮 user / assistant 消息落库。
 * <p>
 * 排在 ResponderNode(@Order 3) 之后：落库的 assistant 内容取自 {@code RuntimeResult.data}，
 * 必须等模型作答完成，历史里才是"回答"而不是原始工具输出。
 * <p>
 * 设计取舍：
 * - 记忆是增强能力，落库失败只记录 warn，不能让主流程失败
 * - assistant 内容优先取 RuntimeResult.data；非字符串时序列化为 JSON；
 *   执行失败时记录失败原因，保证下一轮能看到“上一轮失败了”
 * - 无 conversationId 时跳过，行为与改造前一致
 * <p>
 * 符合 AP-019: AgentContext 不是长期存储（会话历史必须落库，不能只留在 Context 里）
 * 符合 AP-037: ExecutionHistory 是系统记忆来源之一（本节点负责会话记忆）
 */
@Slf4j
@Component
@Order(4)
@RequiredArgsConstructor
public class MemoryPersistNode implements PipelineNode {

    private final MemoryService memoryService;
    private final ObjectMapper objectMapper;

    @Override
    public RuntimeResult execute(Agent agent, AgentContext context, RuntimeResult result) {
        String conversationId = context.getConversationId();
        if (!StringUtils.hasText(conversationId)) {
            log.debug("无 conversationId，跳过记忆持久化");
            return result;
        }

        String traceId = StringUtils.hasText(result.getTraceId())
                ? result.getTraceId()
                : context.getTraceId();

        try {
            memoryService.appendUserMessage(conversationId, context.getAgentId(), context.getUserId(),
                    context.getUserInput(), traceId);

            String assistantContent = buildAssistantContent(context, result);
            if (StringUtils.hasText(assistantContent)) {
                memoryService.appendAssistantMessage(conversationId, context.getAgentId(), context.getUserId(),
                        assistantContent, traceId);
            }
            log.info("记忆持久化完成: conversationId={}, traceId={}", conversationId, traceId);
        } catch (Exception e) {
            // 记忆失败不影响主流程
            log.warn("记忆持久化失败，已忽略: conversationId={}, error={}", conversationId, e.getMessage());
        }
        return result;
    }

    /**
     * 组装助手消息内容：成功取最终结果，失败取错误信息
     */
    private String buildAssistantContent(AgentContext context, RuntimeResult result) {
        if (!Boolean.TRUE.equals(result.getSuccess())) {
            String error = StringUtils.hasText(result.getErrorMessage())
                    ? result.getErrorMessage()
                    : "执行失败";
            return "执行失败：" + error;
        }

        Object data = result.getData();
        if (data == null && context.getExecutionPlan() != null) {
            data = context.getExecutionPlan().getResult();
        }
        if (data == null) {
            // 没有回答就不落 assistant 消息：以前这里回落到 message，会把英文
            // "Execution completed successfully" 当成回答存进历史（关闭作答节点时尤其明显）
            return null;
        }
        if (data instanceof String text) {
            return text;
        }
        try {
            return objectMapper.writeValueAsString(data);
        } catch (JsonProcessingException e) {
            log.warn("助手消息序列化失败，改用 toString: {}", e.getMessage());
            return String.valueOf(data);
        }
    }

    @Override
    public String getName() {
        return "MemoryPersistNode";
    }
}
