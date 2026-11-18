package com.example.miniaagent.tool;

import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.tool.model.CapabilityMetadata;
import com.example.miniaagent.tool.model.ToolMetadata;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 规则 Tool 选择器（V1 默认实现）
 * <p>
 * 对应文档中"LLM 负责动态选择"的规则兜底实现（见 docs/design/tool.md）：
 * - 候选 Capability 为空 → null（由 Pipeline 报错）
 * - 有候选 → 取第一个（V1 确定性规则；未来 LLM 将按描述/上下文选择）
 * <p>
 * 当接入 LLM 后，可替换为 LLMSelector，Tool Registry 与 Pipeline 无需修改。
 */
@Slf4j
@Component
public class RuleToolSelector implements ToolSelector {

    @Override
    public String selectCapability(String action, List<CapabilityMetadata> candidates, AgentContext context) {
        if (candidates == null || candidates.isEmpty()) {
            log.warn("No capability candidates for action: {}", action);
            return null;
        }
        // V1 规则：候选唯一或取第一个；未来由 LLM 依据 description 等 Metadata 决策
        CapabilityMetadata selected = candidates.get(0);
        log.info("[RuleSelector] action={} -> capability={} ({} candidates)",
                action, selected.getCapabilityId(), candidates.size());
        return selected.getCapabilityId();
    }

    @Override
    public ToolSelection selectTool(String action, String capabilityId, List<ToolMetadata> candidates, AgentContext context) {
        if (candidates == null || candidates.isEmpty()) {
            log.warn("No tool candidates for action: {} in capability: {}", action, capabilityId);
            return null;
        }
        // V1 规则：候选唯一或取第一个；未来由 LLM 依据 inputSchema/outputSchema/permission 决策
        ToolMetadata selected = candidates.get(0);
        log.info("[RuleSelector] capability={} action={} -> tool={} ({} candidates)",
                capabilityId, action, selected.getToolId(), candidates.size());
        return ToolSelection.rule(selected.getToolId(), "规则选择：取第一个候选");
    }
}
