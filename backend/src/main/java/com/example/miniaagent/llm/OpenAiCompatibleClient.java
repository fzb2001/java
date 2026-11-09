package com.example.miniaagent.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * OpenAI 兼容协议的 LLM 客户端
 * <p>
 * 适用于 DeepSeek、通义、Kimi、硅基流动以及自建中转等提供
 * {@code POST /chat/completions} 的服务。各厂商差异只体现在
 * base-url 与 model 配置上，代码无需改动。
 */
@Slf4j
public class OpenAiCompatibleClient implements LlmClient {

    private static final int ERROR_BODY_LIMIT = 300;

    private final RestClient restClient;
    private final LlmProperties properties;
    private final ObjectMapper objectMapper;

    public OpenAiCompatibleClient(RestClient restClient, LlmProperties properties, ObjectMapper objectMapper) {
        this.restClient = restClient;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override
    public LlmResponse chat(LlmRequest request) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", StringUtils.hasText(request.getModel()) ? request.getModel() : properties.getModel());
        body.put("messages", toWireMessages(request.getMessages()));
        if (request.getTemperature() != null) {
            body.put("temperature", request.getTemperature());
        }
        if (request.getMaxTokens() != null) {
            body.put("max_tokens", request.getMaxTokens());
        }
        if (request.isJsonMode()) {
            body.put("response_format", Map.of("type", "json_object"));
        }

        long start = System.currentTimeMillis();
        try {
            String raw = restClient.post()
                    .uri("/chat/completions")
                    .contentType(MediaType.APPLICATION_JSON)
                    .headers(headers -> {
                        // 未配置 Key 时不发送鉴权头，兼容内网免鉴权网关
                        if (StringUtils.hasText(properties.getApiKey())) {
                            headers.setBearerAuth(properties.getApiKey());
                        }
                    })
                    .body(body)
                    .retrieve()
                    .body(String.class);

            LlmResponse response = parse(raw);
            log.debug("LLM 调用完成: model={}, 耗时={}ms, tokens={}",
                    response.getModel(), System.currentTimeMillis() - start,
                    response.getUsage() != null ? response.getUsage().getTotalTokens() : null);
            return response;
        } catch (RestClientResponseException e) {
            throw new LlmException("LLM 调用失败: HTTP " + e.getStatusCode().value()
                    + " " + abbreviate(e.getResponseBodyAsString()), e);
        } catch (LlmException e) {
            throw e;
        } catch (Exception e) {
            throw new LlmException("LLM 调用失败: " + e.getMessage(), e);
        }
    }

    private List<Map<String, String>> toWireMessages(List<LlmMessage> messages) {
        if (messages == null || messages.isEmpty()) {
            throw new LlmException("LLM 请求缺少 messages");
        }
        return messages.stream()
                .map(message -> Map.of(
                        "role", message.getRole() == null ? "user" : message.getRole(),
                        "content", message.getContent() == null ? "" : message.getContent()))
                .toList();
    }

    private LlmResponse parse(String raw) {
        try {
            JsonNode root = objectMapper.readTree(raw);
            JsonNode choice = root.path("choices").path(0);
            String content = choice.path("message").path("content").asText(null);
            if (!StringUtils.hasText(content)) {
                throw new LlmException("LLM 返回内容为空");
            }

            LlmUsage usage = null;
            JsonNode usageNode = root.path("usage");
            if (!usageNode.isMissingNode()) {
                usage = LlmUsage.builder()
                        .promptTokens(usageNode.path("prompt_tokens").asInt(0))
                        .completionTokens(usageNode.path("completion_tokens").asInt(0))
                        .totalTokens(usageNode.path("total_tokens").asInt(0))
                        .build();
            }

            return LlmResponse.builder()
                    .content(content)
                    .model(root.path("model").asText(properties.getModel()))
                    .finishReason(choice.path("finish_reason").asText(null))
                    .usage(usage)
                    .build();
        } catch (LlmException e) {
            throw e;
        } catch (Exception e) {
            throw new LlmException("LLM 响应解析失败: " + e.getMessage(), e);
        }
    }

    private String abbreviate(String text) {
        if (text == null) {
            return "";
        }
        return text.length() <= ERROR_BODY_LIMIT ? text : text.substring(0, ERROR_BODY_LIMIT) + "...";
    }

    @Override
    public String provider() {
        return "openai-compatible";
    }
}
