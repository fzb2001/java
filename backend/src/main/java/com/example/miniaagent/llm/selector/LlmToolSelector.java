package com.example.miniaagent.llm.selector;

import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.llm.LlmClient;
import com.example.miniaagent.llm.LlmMessage;
import com.example.miniaagent.llm.LlmProperties;
import com.example.miniaagent.llm.LlmRequest;
import com.example.miniaagent.llm.LlmResponse;
import com.example.miniaagent.tool.ToolSelection;
import com.example.miniaagent.tool.ToolSelector;
import com.example.miniaagent.tool.model.CapabilityMetadata;
import com.example.miniaagent.tool.model.ToolMetadata;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 基于 LLM 的工具选择器
 * <p>
 * 设计约束（与团队讨论结论一致）：
 * - 只做 L3（同一 Capability 内的 Tool 选择），Capability 选择仍走规则
 * - 候选唯一时短路，不调用模型（避免无意义的延迟与成本）
 * - 模型输出必须落在候选内，否则回退规则选择
 * - 选择理由随 {@link ToolSelection} 返回，最终写入 ExecutionHistory
 * <p>
 * 未启用、未配置或调用失败时，行为与 {@link com.example.miniaagent.tool.RuleToolSelector} 一致。
 */
@Slf4j
@Component
@Primary
public class LlmToolSelector implements ToolSelector {

    private final LlmClient llmClient;
    private final LlmProperties properties;
    private final ToolSelectionParser selectionParser;
    private final ToolSelector fallbackSelector;

    public LlmToolSelector(LlmClient llmClient,
                           LlmProperties properties,
                           ToolSelectionParser selectionParser,
                           @Qualifier("ruleToolSelector") ToolSelector fallbackSelector) {
        this.llmClient = llmClient;
        this.properties = properties;
        this.selectionParser = selectionParser;
        this.fallbackSelector = fallbackSelector;
    }

    @Override
    public String selectCapability(String action, List<CapabilityMetadata> candidates, AgentContext context) {
        // L2（Capability 选择）不在本期范围，保持规则行为
        return fallbackSelector.selectCapability(action, candidates, context);
    }

    @Override
    public ToolSelection selectTool(String action, String capabilityId,
                                    List<ToolMetadata> candidates, AgentContext context) {
        if (candidates == null || candidates.isEmpty()) {
            return null;
        }
        // 候选唯一：短路，不产生模型调用
        if (candidates.size() == 1) {
            return ToolSelection.single(candidates.get(0).getToolId());
        }
        if (!isAvailable()) {
            return fallbackSelector.selectTool(action, capabilityId, candidates, context);
        }

        long start = System.currentTimeMillis();
        try {
            LlmResponse response = llmClient.chat(LlmRequest.builder()
                    .model(properties.getModel())
                    .messages(List.of(
                            LlmMessage.system(buildSystemPrompt()),
                            LlmMessage.user(buildUserPrompt(action, context, candidates))))
                    .temperature(0.0D)
                    .maxTokens(256)
                    .build());

            context.getLlmCallStats().record(response);

            ToolSelection selection = selectionParser.parse(response.getContent(), candidates);
            log.info("LLM 选择工具: action={}, tool={}, 来源={}, 理由={}, 耗时={}ms",
                    action, selection.toolId(), selection.source(), selection.reason(),
                    System.currentTimeMillis() - start);
            return selection;
        } catch (Exception e) {
            log.warn("LLM 工具选择失败，回退规则选择: {}", e.getMessage());
            ToolSelection ruleSelection = fallbackSelector.selectTool(action, capabilityId, candidates, context);
            if (ruleSelection == null) {
                return null;
            }
            return ToolSelection.fallback(ruleSelection.toolId(), "回退规则：" + e.getMessage());
        }
    }

    private boolean isAvailable() {
        return properties.isEnabled()
                && properties.isToolSelectionEnabled()
                && StringUtils.hasText(properties.getBaseUrl());
    }

    private String buildSystemPrompt() {
        return """
                你是工具选择器。根据用户请求和当前步骤，从候选工具中选一个最合适的。
                只输出 JSON，不要 markdown 代码块，不要任何解释：
                {"toolId":"候选之一","reason":"一句话理由","confidence":0.0}

                规则：
                1. toolId 必须是候选列表中的值，不能编造
                2. 用户明确提到某个维度（磁盘、网络、负载、进程、全面体检）时，选覆盖该维度的工具
                3. 用户没有特别说明时，选覆盖范围更小、成本更低的工具
                4. 覆盖范围相同时，选描述更匹配当前步骤的工具
                """;
    }

    private String buildUserPrompt(String action, AgentContext context, List<ToolMetadata> candidates) {
        StringBuilder prompt = new StringBuilder(512);
        prompt.append("用户请求: ").append(safe(context.getUserInput())).append('\n')
                .append("能力单元: ").append(action).append('\n');
        if (context.getExecutionPlan() != null
                && context.getExecutionPlan().getCurrentStepObj() != null) {
            prompt.append("当前步骤: ")
                    .append(safe(context.getExecutionPlan().getCurrentStepObj().getName()))
                    .append(" — ")
                    .append(safe(context.getExecutionPlan().getCurrentStepObj().getDescription()))
                    .append('\n');
        }
        prompt.append("候选工具:\n");
        int index = 1;
        for (ToolMetadata candidate : candidates) {
            prompt.append(index++).append(". toolId=").append(candidate.getToolId())
                    .append(", name=").append(safe(candidate.getName()))
                    .append(", 说明=").append(safe(candidate.getDescription()))
                    .append(", 权限=").append(safe(candidate.getPermission()))
                    .append(", 输入=").append(candidate.getInputSchema() == null ? "{}" : candidate.getInputSchema())
                    .append('\n');
        }
        return prompt.toString();
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }
}
