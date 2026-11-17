package com.example.miniaagent.tool;

import com.example.miniaagent.planner.port.ActionCatalog;
import com.example.miniaagent.planner.port.ActionDescriptor;
import com.example.miniaagent.planner.port.ToolParameter;
import com.example.miniaagent.tool.model.Capability;
import com.example.miniaagent.tool.model.ToolMetadata;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 能力目录适配器
 * <p>
 * 把 ToolRegistry 中已注册的 Tool 汇总成 Planner 可用的 action 列表，
 * 实现 Planner 侧定义的 {@link ActionCatalog} 端口（依赖倒置）。
 * <p>
 * 本类同时是<b>契约归一化的边界</b>：Tool 侧的 {@link ToolMetadata} 用
 * 「参数名 → 一句中文」描述契约，Planner 侧需要结构化的
 * {@link ToolParameter}。转换只发生在这里，Tool 实现与 Planner 都感知不到对方的数据形态。
 * <p>
 * <b>关于「同一 action 多个 Tool」</b>：本类会把它们折叠成一条 descriptor，
 * 且只保留注册顺序第一个的 description / whenToUse —— 也就是说，
 * 第二个实现的名字与适用场景对模型<b>完全不可见</b>。历史上有过
 * query-metric 与 query-metric-deep 共存于 QUERY_METRIC 的情况，
 * 导致「要不要查负载」这个决策被降级成工具选择器拿一句话去猜（ADR-010 已拆开）。
 * 因此这里保留告警：同一 action 注册多个 Tool 时应先确认是否真的需要折叠。
 * <p>
 * Planner 依然不接触 Tool 实例，只拿到描述对象（ADR-004）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ToolActionCatalog implements ActionCatalog {

    private final ToolRegistry toolRegistry;

    @Override
    public List<ActionDescriptor> listActions() {
        Map<String, ActionContract> contracts = new LinkedHashMap<>();
        List<Capability> capabilities = toolRegistry.getCapabilities();
        if (capabilities == null || capabilities.isEmpty()) {
            return List.of();
        }

        for (Capability capability : capabilities) {
            if (capability == null || capability.getTools() == null) {
                continue;
            }
            for (Tool tool : capability.getTools()) {
                if (tool == null || !StringUtils.hasText(tool.getAction())) {
                    continue;
                }
                ToolMetadata metadata = tool.getMetadata();
                ActionContract contract = contracts.computeIfAbsent(
                        tool.getAction(), action -> new ActionContract());

                if (contract.toolCount > 0) {
                    log.warn("action {} 注册了多个 Tool（新增 {}），描述与参数将折叠为一条，"
                                    + "该 Tool 的适用场景对模型不可见；如需分别可辨识请拆成不同 action",
                            tool.getAction(), metadata == null ? "unknown" : metadata.getToolId());
                }
                contract.toolCount++;

                if (metadata != null) {
                    fillFirstNonBlank(contract, metadata);
                    mergeInputParams(contract.inputParams, metadata.getInputSchema());
                    mergeProvides(contract.provides, metadata.getOutputSchema());
                }
            }
        }

        return contracts.entrySet().stream()
                .map(entry -> new ActionDescriptor(
                        entry.getKey(),
                        entry.getValue().description,
                        entry.getValue().whenToUse,
                        entry.getValue().whenNotToUse,
                        entry.getValue().inputParams,
                        entry.getValue().provides))
                .toList();
    }

    /**
     * 描述类字段一律取首个非空：注册顺序在前的是基础版，其描述代表该 action 的主语义
     */
    private void fillFirstNonBlank(ActionContract contract, ToolMetadata metadata) {
        if (!StringUtils.hasText(contract.description)) {
            contract.description = metadata.getDescription();
        }
        if (!StringUtils.hasText(contract.whenToUse)) {
            contract.whenToUse = metadata.getWhenToUse();
        }
        if (!StringUtils.hasText(contract.whenNotToUse)) {
            contract.whenNotToUse = metadata.getWhenNotToUse();
        }
    }

    /**
     * 合并入参契约；同名参数保留首次出现的声明，避免基础版说明被覆盖
     */
    private void mergeInputParams(Map<String, ToolParameter> target, Map<String, Object> schema) {
        if (schema == null || schema.isEmpty()) {
            return;
        }
        for (Map.Entry<String, Object> entry : schema.entrySet()) {
            if (!StringUtils.hasText(entry.getKey())) {
                continue;
            }
            target.putIfAbsent(entry.getKey(), ToolParameter.parse(entry.getKey(), entry.getValue()));
        }
    }

    /**
     * 合并产出字段名（去重保序）
     */
    private void mergeProvides(List<String> target, Map<String, Object> schema) {
        if (schema == null || schema.isEmpty()) {
            return;
        }
        for (String key : schema.keySet()) {
            if (!StringUtils.hasText(key) || target.contains(key)) {
                continue;
            }
            target.add(key);
        }
    }

    /**
     * 单个 action 的契约汇总载体
     */
    private static class ActionContract {
        private String description;
        private String whenToUse;
        private String whenNotToUse;
        private int toolCount;
        private final Map<String, ToolParameter> inputParams = new LinkedHashMap<>();
        private final List<String> provides = new ArrayList<>();
    }
}
