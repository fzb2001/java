package com.example.miniaagent.llm;

import com.example.miniaagent.toolcalling.ToolDefinition;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * OpenAI 兼容协议的 LLM 客户端
 * <p>
 * 通过 {@code POST {baseUrl}/chat/completions} 调用任意兼容 OpenAI Chat Completions
 * 协议的大模型服务（OpenAI / DeepSeek / Qwen / GLM 等）。
 * <p>
 * 支持多模型与 Tool Calling：
 * - 请求构建 tools 数组（ToolDefinition → OpenAI function）
 * - 消息按 OpenAI wire format 组装（含 tool_call / tool 角色）
 * - 解析响应中的 tool_calls（同步 message.tool_calls / 流式 delta.tool_calls）
 */
@Slf4j
@Component
public class OpenAiLlmClient implements LlmClient {

    private final LlmProperties properties;
    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public OpenAiLlmClient(LlmProperties properties, RestClient.Builder restClientBuilder, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.restClient = restClientBuilder.build();
    }

    @Override
    public boolean isConfigured() {
        return properties.isConfigured();
    }

    @Override
    public List<LlmModelInfo> listModels() {
        return properties.getConfiguredModels().stream().map(LlmModelInfo::of).toList();
    }

    @Override
    public String getModelName() {
        LlmProperties.LlmModel model = properties.resolve(null);
        return model == null ? "" : model.getModel();
    }

    @Override
    public String chat(List<LlmMessage> messages) {
        return chat((String) null, messages);
    }

    @Override
    public String chat(String modelName, List<LlmMessage> messages) {
        LlmResponse response = chat(modelName, messages, List.of());
        return response.content() == null ? "" : response.content();
    }

    @Override
    public LlmResponse chat(String modelName, List<LlmMessage> messages, List<ToolDefinition> tools) {
        LlmProperties.LlmModel model = requireModel(modelName);
        if (messages == null || messages.isEmpty()) {
            throw new LlmException("消息列表不能为空");
        }

        Map<String, Object> requestBody = new LinkedHashMap<>();
        requestBody.put("model", model.getModel());
        requestBody.put("messages", buildMessagesJson(messages));
        requestBody.put("temperature", model.getTemperature());
        if (tools != null && !tools.isEmpty()) {
            requestBody.put("tools", buildToolsJson(tools));
        }

        String url = buildChatUrl(model);
        log.info("LLM chat request: url={}, model={}, messages={}, tools={}",
                url, model.getModel(), messages.size(), tools == null ? 0 : tools.size());

        long start = System.currentTimeMillis();
        String responseBody;
        try {
            responseBody = restClient.post()
                    .uri(url)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + model.getApiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(requestBody)
                    .retrieve()
                    .body(String.class);
        } catch (Exception e) {
            throw new LlmException("调用 LLM 失败: " + e.getMessage(), e);
        }

        log.info("LLM chat response in {}ms", System.currentTimeMillis() - start);
        return parseResponse(responseBody);
    }

    @Override
    public void stream(List<LlmMessage> messages, Consumer<String> onChunk) {
        stream((String) null, messages, onChunk);
    }

    @Override
    public void stream(String modelName, List<LlmMessage> messages, Consumer<String> onChunk) {
        streamChat(modelName, messages, List.of(), onChunk, ignored -> {
        });
    }

    @Override
    public void streamChat(String modelName, List<LlmMessage> messages, List<ToolDefinition> tools,
                           Consumer<String> onContent, Consumer<List<ToolCall>> onToolCalls) {
        LlmProperties.LlmModel model = requireModel(modelName);
        if (messages == null || messages.isEmpty()) {
            throw new LlmException("消息列表不能为空");
        }

        Map<String, Object> requestBody = new LinkedHashMap<>();
        requestBody.put("model", model.getModel());
        requestBody.put("messages", buildMessagesJson(messages));
        requestBody.put("temperature", model.getTemperature());
        requestBody.put("stream", true);
        if (tools != null && !tools.isEmpty()) {
            requestBody.put("tools", buildToolsJson(tools));
        }

        String url = buildChatUrl(model);
        log.info("LLM stream request: url={}, model={}, messages={}, tools={}",
                url, model.getModel(), messages.size(), tools == null ? 0 : tools.size());

        // 流式 Tool Call 累积器（按 index）
        Map<Integer, ToolCallAccumulator> acc = new LinkedHashMap<>();

        restClient.post()
                .uri(url)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + model.getApiKey())
                .contentType(MediaType.APPLICATION_JSON)
                .body(requestBody)
                .exchange((request, response) -> {
                    if (response.getStatusCode().isError()) {
                        throw new LlmException("调用 LLM 失败: HTTP " + response.getStatusCode());
                    }
                    try (BufferedReader reader = new BufferedReader(
                            new InputStreamReader(response.getBody(), StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = reader.readLine()) != null) {
                            if (line.startsWith("data:")) {
                                String payload = line.substring(5).trim();
                                if (payload.isEmpty()) {
                                    continue;
                                }
                                if ("[DONE]".equals(payload)) {
                                    break;
                                }
                                parseStreamDelta(payload, onContent, acc);
                            }
                        }
                    }
                    return null;
                });

        // 流结束：组装 Tool Call 列表并回调
        List<ToolCall> toolCalls = new ArrayList<>();
        for (ToolCallAccumulator a : acc.values()) {
            toolCalls.add(new ToolCall(a.id, a.name, a.arguments.toString()));
        }
        onToolCalls.accept(toolCalls);
    }

    // ---------- 请求构建 ----------

    /**
     * 将 LlmMessage 列表组装为 OpenAI wire format（Map 结构，避免业务对象与 Provider 格式耦合）
     */
    private List<Map<String, Object>> buildMessagesJson(List<LlmMessage> messages) {
        List<Map<String, Object>> list = new ArrayList<>();
        for (LlmMessage m : messages) {
            Map<String, Object> json = new LinkedHashMap<>();
            json.put("role", m.getRole());
            if ("assistant".equals(m.getRole()) && m.getToolCalls() != null && !m.getToolCalls().isEmpty()) {
                json.put("content", m.getContent() == null ? null : m.getContent());
                List<Map<String, Object>> toolCalls = new ArrayList<>();
                for (ToolCall tc : m.getToolCalls()) {
                    Map<String, Object> tcJson = new LinkedHashMap<>();
                    tcJson.put("id", tc.getId());
                    tcJson.put("type", "function");
                    Map<String, Object> fn = new LinkedHashMap<>();
                    fn.put("name", tc.getToolCode());
                    fn.put("arguments", tc.getArguments());
                    tcJson.put("function", fn);
                    toolCalls.add(tcJson);
                }
                json.put("tool_calls", toolCalls);
            } else if ("tool".equals(m.getRole())) {
                json.put("tool_call_id", m.getToolCallId());
                json.put("content", m.getContent());
            } else {
                json.put("content", m.getContent());
            }
            list.add(json);
        }
        return list;
    }

    /**
     * 将 ToolDefinition 列表组装为 OpenAI tools 数组
     */
    private List<Map<String, Object>> buildToolsJson(List<ToolDefinition> definitions) {
        List<Map<String, Object>> tools = new ArrayList<>();
        for (ToolDefinition def : definitions) {
            Map<String, Object> tool = new LinkedHashMap<>();
            tool.put("type", "function");
            Map<String, Object> fn = new LinkedHashMap<>();
            fn.put("name", def.getCode());
            fn.put("description", def.getDescription());
            if (def.getInputSchema() != null && !def.getInputSchema().isBlank()) {
                try {
                    fn.put("parameters", objectMapper.readTree(def.getInputSchema()));
                } catch (Exception e) {
                    log.warn("Invalid inputSchema for tool {}: {}", def.getCode(), e.getMessage());
                }
            }
            tool.put("function", fn);
            tools.add(tool);
        }
        return tools;
    }

    // ---------- 响应解析 ----------

    /**
     * 解析 OpenAI 兼容响应：content + tool_calls
     */
    private LlmResponse parseResponse(String responseBody) {
        try {
            JsonNode root = objectMapper.readTree(responseBody);
            JsonNode choices = root.path("choices");
            if (choices.isArray() && !choices.isEmpty()) {
                JsonNode message = choices.get(0).path("message");
                String content = message.path("content").isMissingNode()
                        ? null : message.path("content").asText(null);
                List<ToolCall> toolCalls = parseToolCalls(message.path("tool_calls"));
                return new LlmResponse(content, toolCalls);
            }
            JsonNode error = root.path("error");
            String errorMsg = error.isMissingNode() ? "响应格式异常" : error.path("message").asText("未知错误");
            throw new LlmException("LLM 响应解析失败: " + errorMsg + "，原始响应: " + truncate(responseBody));
        } catch (LlmException e) {
            throw e;
        } catch (Exception e) {
            throw new LlmException("LLM 响应解析异常: " + e.getMessage() + "，原始响应: " + truncate(responseBody), e);
        }
    }

    /**
     * 解析 message.tool_calls 数组
     */
    private List<ToolCall> parseToolCalls(JsonNode toolCallsNode) {
        List<ToolCall> result = new ArrayList<>();
        if (toolCallsNode == null || !toolCallsNode.isArray()) {
            return result;
        }
        for (JsonNode tc : toolCallsNode) {
            String id = tc.path("id").asText(null);
            String name = tc.path("function").path("name").asText(null);
            String args = tc.path("function").path("arguments").asText(null);
            if (name == null) {
                continue;
            }
            result.add(new ToolCall(id, name, args == null ? "" : args));
        }
        return result;
    }

    /**
     * 解析流式响应中的一个 data 片段：内容分片回调 + Tool Call 分片累积
     */
    private void parseStreamDelta(String payload, Consumer<String> onContent,
                                  Map<Integer, ToolCallAccumulator> acc) {
        try {
            JsonNode root = objectMapper.readTree(payload);
            JsonNode choices = root.path("choices");
            if (!choices.isArray() || choices.isEmpty()) {
                return;
            }
            JsonNode delta = choices.get(0).path("delta");
            JsonNode content = delta.path("content");
            if (content.isTextual() && !content.asText().isEmpty()) {
                onContent.accept(content.asText());
            }
            JsonNode toolCalls = delta.path("tool_calls");
            if (toolCalls.isArray()) {
                for (JsonNode tc : toolCalls) {
                    int index = tc.path("index").asInt(0);
                    ToolCallAccumulator a = acc.computeIfAbsent(index, k -> new ToolCallAccumulator());
                    if (tc.has("id") && tc.path("id").isTextual()) {
                        a.id = tc.path("id").asText();
                    }
                    JsonNode fn = tc.path("function");
                    if (fn.has("name") && fn.path("name").isTextual()) {
                        a.name = fn.path("name").asText();
                    }
                    if (fn.has("arguments") && fn.path("arguments").isTextual()) {
                        a.arguments.append(fn.path("arguments").asText());
                    }
                }
            }
        } catch (Exception e) {
            log.debug("Skip unparsable stream chunk: {}", truncate(payload));
        }
    }

    /** 流式 Tool Call 累积器 */
    private static class ToolCallAccumulator {
        String id;
        String name;
        StringBuilder arguments = new StringBuilder();
    }

    // ---------- 其它 ----------

    private LlmProperties.LlmModel requireModel(String modelName) {
        LlmProperties.LlmModel model = properties.resolve(modelName);
        if (model == null || !isValid(model)) {
            throw new LlmException("LLM 未配置：请在 application.yml 的 mini-agent.llm.models 中配置 base-url/api-key/model");
        }
        return model;
    }

    private boolean isValid(LlmProperties.LlmModel model) {
        return model.getBaseUrl() != null && !model.getBaseUrl().isBlank()
                && model.getApiKey() != null && !model.getApiKey().isBlank()
                && model.getModel() != null && !model.getModel().isBlank();
    }

    private String buildChatUrl(LlmProperties.LlmModel model) {
        String base = model.getBaseUrl();
        if (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base + "/chat/completions";
    }

    private String truncate(String s) {
        if (s == null) {
            return "";
        }
        return s.length() > 500 ? s.substring(0, 500) + "..." : s;
    }
}
