package com.example.miniaagent.llm;

import com.example.miniaagent.llm.stream.SseStreamParser;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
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

    /**
     * 显式声明 UTF-8
     * <p>
     * 不带 charset 的 {@code application/json} 会让部分网关按 ISO-8859-1 解析请求体，
     * 中文提示词变成乱码送达模型，模型再输出结构错乱的 JSON（实测智谱端点即如此：
     * 返回里中文字段名被破坏成 {@code "action!!"}，解析必然失败）。
     */
    private static final MediaType JSON_UTF8 =
            new MediaType(MediaType.APPLICATION_JSON, StandardCharsets.UTF_8);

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
        Map<String, Object> body = buildBody(request);

        long start = System.currentTimeMillis();
        try {
            String raw = restClient.post()
                    .uri("/chat/completions")
                    .contentType(JSON_UTF8)
                    .headers(this::applyAuth)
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
        } catch (ResourceAccessException e) {
            throw endpointUnreachable(e, "LLM 调用失败");
        } catch (LlmException e) {
            throw e;
        } catch (Exception e) {
            throw new LlmException("LLM 调用失败: " + e.getMessage(), e);
        }
    }

    @Override
    public LlmResponse streamChat(LlmRequest request, LlmStreamHandler handler) {
        Map<String, Object> body = buildBody(request);
        body.put("stream", true);
        if (properties.isStreamIncludeUsage()) {
            body.put("stream_options", Map.of("include_usage", true));
        }

        long start = System.currentTimeMillis();
        try {
            LlmResponse response = restClient.post()
                    .uri("/chat/completions")
                    .contentType(JSON_UTF8)
                    .accept(MediaType.TEXT_EVENT_STREAM)
                    .headers(this::applyAuth)
                    .body(body)
                    .exchange((req, res) -> {
                        if (res.getStatusCode().isError()) {
                            throw new IOException("HTTP " + res.getStatusCode().value()
                                    + " " + abbreviate(readAll(res.getBody())));
                        }
                        // 逐行读，不整体缓冲：setReadTimeout 是「读空闲超时」，正好符合 SSE 语义
                        Reader reader = new InputStreamReader(res.getBody(), StandardCharsets.UTF_8);
                        return new SseStreamParser(objectMapper, resolveModel(request)).parse(reader, handler);
                    });

            log.debug("LLM 流式调用完成: model={}, 耗时={}ms, 字符数={}, finishReason={}",
                    response.getModel(), System.currentTimeMillis() - start,
                    response.getContent() == null ? 0 : response.getContent().length(),
                    response.getFinishReason());
            return response;
        } catch (ResourceAccessException e) {
            throw endpointUnreachable(e, "LLM 流式调用失败");
        } catch (LlmException e) {
            throw e;
        } catch (Exception e) {
            throw new LlmException("LLM 流式调用失败: " + e.getMessage(), e);
        }
    }

    /**
     * 构造请求体：chat 与 streamChat 共用，避免两份逻辑漂移
     */
    private Map<String, Object> buildBody(LlmRequest request) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", resolveModel(request));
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
        // 工具声明只在显式传入时发送：规划模式（纯 JSON 输出）不带该字段，避免端点行为漂移
        if (request.getTools() != null && !request.getTools().isEmpty()) {
            body.put("tools", request.getTools());
        }
        // 只在不允许思考时发送该字段；开启（默认）时不发，避免不支持它的端点报错
        if (!properties.isThinkingEnabled()) {
            body.put("thinking", Map.of("type", "disabled"));
        }
        return body;
    }

    private String resolveModel(LlmRequest request) {
        return StringUtils.hasText(request.getModel()) ? request.getModel() : properties.getModel();
    }

    private void applyAuth(HttpHeaders headers) {
        // 未配置 Key 时不发送鉴权头，兼容内网免鉴权网关
        if (StringUtils.hasText(properties.getApiKey())) {
            headers.setBearerAuth(properties.getApiKey());
        }
    }

    private String readAll(InputStream inputStream) {
        if (inputStream == null) {
            return "";
        }
        try {
            return new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    /**
     * 消息序列化
     * <p>
     * 三种形态必须分开处理，不能统一成 {@code {role, content}}：
     * <ul>
     *   <li>assistant 发起调用：必须带 {@code tool_calls}，否则下一轮模型看不到自己调过什么</li>
     *   <li>tool 结果：必须带 {@code tool_call_id}，协议靠它配对</li>
     *   <li>普通消息：保持两字段，避免部分端点对多余空字段报错</li>
     * </ul>
     */
    private List<Map<String, Object>> toWireMessages(List<LlmMessage> messages) {
        if (messages == null || messages.isEmpty()) {
            throw new LlmException("LLM 请求缺少 messages");
        }
        List<Map<String, Object>> wire = new java.util.ArrayList<>(messages.size());
        for (LlmMessage message : messages) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("role", message.getRole() == null ? "user" : message.getRole());
            item.put("content", message.getContent() == null ? "" : message.getContent());
            if (message.getToolCalls() != null && !message.getToolCalls().isEmpty()) {
                item.put("tool_calls", toWireToolCalls(message.getToolCalls()));
            }
            if (StringUtils.hasText(message.getToolCallId())) {
                item.put("tool_call_id", message.getToolCallId());
            }
            wire.add(item);
        }
        return wire;
    }

    private List<Map<String, Object>> toWireToolCalls(List<LlmToolCall> toolCalls) {
        List<Map<String, Object>> wire = new java.util.ArrayList<>(toolCalls.size());
        for (LlmToolCall call : toolCalls) {
            Map<String, Object> function = new LinkedHashMap<>();
            function.put("name", call.getName());
            function.put("arguments", StringUtils.hasText(call.getArguments()) ? call.getArguments() : "{}");

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", StringUtils.hasText(call.getId()) ? call.getId() : "call_0");
            item.put("type", "function");
            item.put("function", function);
            wire.add(item);
        }
        return wire;
    }

    /**
     * 解析非流式响应
     * <p>
     * 与流式入口共用同一个解析器，保证两边的字段读取口径一致。
     */
    private LlmResponse parse(String raw) {
        return new SseStreamParser(objectMapper, properties.getModel()).parseFull(raw);
    }

    /**
     * 端点不可达（连接被拒 / 读超时）
     * <p>
     * 这是最常见的故障：模型服务没起来、base-url 写错、网络不通。
     * 仅抛出底层 I/O 报文对使用者没有行动指引，这里补上该查什么。
     */
    private LlmException endpointUnreachable(Exception cause, String prefix) {
        return new LlmException(prefix + "：端点不可达（" + properties.getBaseUrl() + "）—— "
                + cause.getMessage()
                + "。请确认模型服务已启动，或检查 LLM_BASE_URL 配置", cause);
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
