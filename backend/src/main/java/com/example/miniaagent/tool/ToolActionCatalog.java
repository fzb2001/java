package com.example.miniaagent.tool;

import com.example.miniaagent.planner.port.ActionCatalog;
import com.example.miniaagent.planner.port.ActionDescriptor;
import com.example.miniaagent.tool.model.Capability;
import com.example.miniaagent.tool.model.ToolMetadata;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 能力目录适配器
 * <p>
 * 把 ToolRegistry 中已注册的 Tool 汇总成 Planner 可用的 action 列表，
 * 实现 Planner 侧定义的 {@link ActionCatalog} 端口（依赖倒置）。
 * <p>
 * 除 action 与描述外，还从 {@link ToolMetadata#getInputSchema()} /
 * {@link ToolMetadata#getOutputSchema()} 汇总参数契约：
 * - 同一 action 有多个 Tool 实现时（如基础版 / 深度版），取**并集**，
 *   保证模型能看到的参数集覆盖任意一个实现，不因选择器挑了哪个而失配；
 * - 输入取并集是安全的：所有实现共享同一入参契约（ADR-005 的前提）；
 * - 输出取并集后，深度版独有字段也会出现，规划时不会因缺字段而猜错键名。
 * <p>
 * Planner 依然不接触 Tool 实例，只拿到字符串描述（ADR-004）。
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
                // 同一 action 多个实现时保留首个非空描述（注册顺序在前的是基础版）
                if (!StringUtils.hasText(contract.description) && metadata != null) {
                    contract.description = metadata.getDescription();
                }
                if (metadata != null) {
                    mergeSchema(contract.inputParams, metadata.getInputSchema());
                    mergeSchema(contract.outputFields, metadata.getOutputSchema());
                }
            }
        }

        return contracts.entrySet().stream()
                .map(entry -> new ActionDescriptor(
                        entry.getKey(),
                        entry.getValue().description,
                        entry.getValue().inputParams,
                        entry.getValue().outputFields))
                .toList();
    }

    /**
     * 合并单个实现的 schema 到汇总表；同名键保留首次出现的说明，避免基础版描述被覆盖
     */
    private void mergeSchema(Map<String, String> target, Map<String, Object> schema) {
        if (schema == null || schema.isEmpty()) {
            return;
        }
        for (Map.Entry<String, Object> entry : schema.entrySet()) {
            if (!StringUtils.hasText(entry.getKey())) {
                continue;
            }
            target.putIfAbsent(entry.getKey(), renderValue(entry.getValue()));
        }
    }

    private String renderValue(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    /**
     * 单个 action 的契约汇总载体
     */
    private static class ActionContract {
        private String description;
        private final Map<String, String> inputParams = new LinkedHashMap<>();
        private final Map<String, String> outputFields = new LinkedHashMap<>();
    }
}
