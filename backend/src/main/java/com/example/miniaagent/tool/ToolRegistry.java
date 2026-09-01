package com.example.miniaagent.tool;

import com.example.miniaagent.tool.model.Capability;
import com.example.miniaagent.tool.model.CapabilityMetadata;
import com.example.miniaagent.tool.model.ToolMetadata;

import java.util.List;

/**
 * Tool Registry（工具注册中心）接口
 * <p>
 * Agent Runtime 的能力管理中心（ADR-001）。
 * 一级管理 Capability，Capability 内部管理 Tool。
 * <p>
 * 职责边界（ADR-009）：
 * <pre>
 * 负责：✓ Capability 管理  ✓ Tool 管理  ✓ Metadata 管理
 *       ✓ 能力匹配        ✓ Tool 定位   ✓ Tool 注册
 * 不负责：✗ Planner  ✗ Pipeline  ✗ LLM 决策  ✗ 业务判断  ✗ Tool 执行
 * </pre>
 * 决策（Capability / Tool 选择）由 ToolSelector（V1 规则 / 未来 LLM）完成，
 * 本接口只提供候选 Metadata 与按 ID 定位 Tool 实例（ADR-004 / ADR-005）。
 * <p>
 * 符合 AP-015: Tool 负责提供具体能力
 * 符合 AP-016: ExecutionPlan 不绑定 Tool
 * 符合 AP-021: Tool 调用必须经过管理层
 * 符合 AP-033: Action 与 Tool 分离
 */
public interface ToolRegistry {

    /**
     * 注册一个 Capability（含其下所有 Tool）
     * <p>
     * V1 采用开发人员手工注册（ADR-006），接口抽象为 Tool Registration，为未来自动发现 / MCP 保留扩展（ADR-007）。
     *
     * @param capability 能力域（含 metadata 与 tools）
     */
    void registerCapability(Capability capability);

    /**
     * 根据 capabilityId 获取 Capability
     *
     * @param capabilityId 能力唯一标识
     * @return Capability，不存在返回 null
     */
    Capability getCapability(String capabilityId);

    /**
     * 获取全部已注册 Capability
     *
     * @return Capability 列表
     */
    List<Capability> getCapabilities();

    /**
     * 能力匹配（Capability Matching）：根据 Action 筛选相关 Capability
     * <p>
     * 返回包含能执行该 Action 的 Tool 的能力元数据（候选 Capability），供决策层选择。
     *
     * @param action 能力单元标识，如 "QUERY_METRIC"
     * @return 候选 Capability Metadata 列表（决策层仅获取 Metadata，不含 Tool 实例）
     */
    List<CapabilityMetadata> matchCapabilities(String action);

    /**
     * 获取指定 Capability 下、能执行指定 Action 的候选 Tool Metadata
     * <p>
     * 供决策层在选定 Capability 后选择具体 Tool（仅 Metadata）。
     *
     * @param capabilityId 能力唯一标识
     * @param action       能力单元标识，可为 null（表示返回该能力下全部 Tool）
     * @return 候选 Tool Metadata 列表
     */
    List<ToolMetadata> getToolMetadata(String capabilityId, String action);

    /**
     * Tool 定位（Tool Resolution）：根据 capabilityId + toolId 解析 Tool 实例
     * <p>
     * 决策层完成选择后，由本接口定位真正的 Tool 实例交给 Pipeline 执行（ADR-005）。
     *
     * @param capabilityId 能力唯一标识
     * @param toolId       工具唯一标识
     * @return Tool 实例，不存在返回 null
     */
    Tool resolveTool(String capabilityId, String toolId);

    /**
     * 判断是否存在指定 capabilityId 的 Capability
     *
     * @param capabilityId 能力唯一标识
     * @return 是否存在
     */
    boolean hasCapability(String capabilityId);
}
