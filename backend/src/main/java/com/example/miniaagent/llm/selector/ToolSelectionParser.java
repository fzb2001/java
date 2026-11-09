package com.example.miniaagent.llm.selector;

import com.example.miniaagent.llm.LlmJson;
import com.example.miniaagent.tool.ToolSelection;
import com.example.miniaagent.tool.model.ToolMetadata;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 工具选择应答解析器
 * <p>
 * 校验模型返回的 toolId 必须落在候选集合内，
 * 否则视为非法输出，由调用方回退规则选择。
 */
@Component
@RequiredArgsConstructor
public class ToolSelectionParser {

    private final ObjectMapper objectMapper;

    /**
     * 解析模型返回的工具选择结果
     *
     * @param raw        模型原始输出
     * @param candidates 候选工具
     * @return 合法的选择结果
     * @throws IllegalArgumentException 输出为空、非 JSON 或 toolId 不在候选内
     */
    public ToolSelection parse(String raw, List<ToolMetadata> candidates) {
        if (candidates == null || candidates.isEmpty()) {
            throw new IllegalArgumentException("没有候选工具");
        }

        JsonNode node;
        try {
            node = objectMapper.readTree(LlmJson.extractObject(raw));
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("选择结果解析失败: " + e.getMessage(), e);
        }

        String toolId = node.path("toolId").asText("").trim();
        if (!StringUtils.hasText(toolId)) {
            throw new IllegalArgumentException("缺少 toolId");
        }
        boolean inCandidates = candidates.stream()
                .anyMatch(candidate -> toolId.equals(candidate.getToolId()));
        if (!inCandidates) {
            throw new IllegalArgumentException("toolId 不在候选内: " + toolId);
        }

        String reason = node.path("reason").asText("").trim();
        return ToolSelection.llm(toolId, StringUtils.hasText(reason) ? reason : "模型未给出理由");
    }
}
