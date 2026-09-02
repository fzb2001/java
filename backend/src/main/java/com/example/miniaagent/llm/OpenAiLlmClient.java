package com.example.miniaagent.llm;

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
 * 支持多模型：每次调用按 modelName 解析出对应的 base-url / api-key / model 进行路由。
 * <p>
 * 请求体：
 * <pre>
 * { "model": "...", "messages": [{"role":"system","content":"..."},...], "temperature": 0.7 }
 * </pre>
 * 非流式取 {@code choices[0].message.content}；流式逐行解析 {@code choices[0].delta.content}。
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
        LlmProperties.LlmModel model = requireModel(modelName);
        if (messages == null || messages.isEmpty()) {
            throw new LlmException("消息列表不能为空");
        }

        Map<String, Object> requestBody = new LinkedHashMap<>();
        requestBody.put("model", model.getModel());
        requestBody.put("messages", messages);
        requestBody.put("temperature", model.getTemperature());

        String url = buildChatUrl(model);
        log.info("LLM chat request: url={}, model={}, messages={}", url, model.getModel(), messages.size());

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
        return parseContent(responseBody);
    }

    @Override
    public void stream(List<LlmMessage> messages, Consumer<String> onChunk) {
        stream((String) null, messages, onChunk);
    }

    @Override
    public void stream(String modelName, List<LlmMessage> messages, Consumer<String> onChunk) {
        LlmProperties.LlmModel model = requireModel(modelName);
        if (messages == null || messages.isEmpty()) {
            throw new LlmException("消息列表不能为空");
        }

        Map<String, Object> requestBody = new LinkedHashMap<>();
        requestBody.put("model", model.getModel());
        requestBody.put("messages", messages);
        requestBody.put("temperature", model.getTemperature());
        requestBody.put("stream", true);

        String url = buildChatUrl(model);
        log.info("LLM stream request: url={}, model={}, messages={}", url, model.getModel(), messages.size());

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
                                parseStreamDelta(payload, onChunk);
                            }
                        }
                    }
                    return null;
                });
    }

    /**
     * 解析模型配置，无可用模型时抛异常
     */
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

    /**
     * 拼接 Chat Completions 端点地址
     */
    private String buildChatUrl(LlmProperties.LlmModel model) {
        String base = model.getBaseUrl();
        if (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base + "/chat/completions";
    }

    /**
     * 从 OpenAI 兼容响应中提取 choices[0].message.content
     */
    private String parseContent(String responseBody) {
        try {
            JsonNode root = objectMapper.readTree(responseBody);
            JsonNode choices = root.path("choices");
            if (choices.isArray() && !choices.isEmpty()) {
                JsonNode content = choices.get(0).path("message").path("content");
                if (!content.isMissingNode() && content.isTextual()) {
                    return content.asText();
                }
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
     * 解析流式响应中的一个 data 片段，提取 choices[0].delta.content 并回调
     */
    private void parseStreamDelta(String payload, Consumer<String> onChunk) {
        try {
            JsonNode root = objectMapper.readTree(payload);
            JsonNode choices = root.path("choices");
            if (choices.isArray() && !choices.isEmpty()) {
                JsonNode content = choices.get(0).path("delta").path("content");
                if (content.isTextual() && !content.asText().isEmpty()) {
                    onChunk.accept(content.asText());
                }
            }
        } catch (Exception e) {
            log.debug("Skip unparsable stream chunk: {}", truncate(payload));
        }
    }

    private String truncate(String s) {
        if (s == null) {
            return "";
        }
        return s.length() > 500 ? s.substring(0, 500) + "..." : s;
    }
}
