package com.example.miniaagent.tool;

import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.tool.model.CapabilityMetadata;
import com.example.miniaagent.tool.model.ToolMetadata;

import java.util.List;

/**
 * Tool 选择器（决策层）
 * <p>
 * 对应文档中"LLM 负责动态选择"的角色（见 docs/design/tool.md）：
 * 在 Tool Registry 提供的候选 Metadata 中，选择 Capability 与 Tool。
 * <p>
 * 职责边界：
 * - Tool Registry：管理 / 筛选 / 定位（提供候选）
 * - ToolSelector：做选择（决策）
 * - Pipeline：执行
 * <p>
 * V1 实现为 {@link RuleToolSelector}（确定性规则，LLM 选择器的占位）；
 * 未来接入 LLM 后，可替换为 LLMSelector 而不影响 Registry 与 Pipeline。
 * <p>
 * 符合 AP-021: Tool 调用必须经过管理层
 */
public interface ToolSelector {

    /**
     * 第一阶段：从 Action 的候选 Capability 中选择一个，返回 capabilityId
     *
     * @param action     能力单元标识，如 "QUERY_METRIC"
     * @param candidates 候选 Capability Metadata（由 ToolRegistry.matchCapabilities 提供）
     * @param context    Agent 运行上下文
     * @return 选中的 capabilityId；无候选或无法决策返回 null
     */
    String selectCapability(String action, List<CapabilityMetadata> candidates, AgentContext context);

    /**
     * 第二阶段：在已选 Capability 下的候选 Tool 中选择一个
     * <p>
     * 返回 {@link ToolSelection} 而不是裸 toolId，是为了把"选择理由"和"决策来源"
     * 一并传递给执行层，写入 ExecutionHistory，便于追踪与回放。
     *
     * @param action       能力单元标识
     * @param capabilityId 已选中的能力标识
     * @param candidates   候选 Tool Metadata（由 ToolRegistry.getToolMetadata 提供）
     * @param context      Agent 运行上下文
     * @return 选择结果；无候选或无法决策返回 null
     */
    ToolSelection selectTool(String action, String capabilityId, List<ToolMetadata> candidates, AgentContext context);
}
