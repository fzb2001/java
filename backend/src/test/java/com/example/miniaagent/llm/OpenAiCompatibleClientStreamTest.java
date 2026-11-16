package com.example.miniaagent.llm;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * OpenAI 兼容客户端的流式调用单测
 * <p>
 * 用 {@link MockRestServiceServer} 拦截 HTTP，不依赖网络与真实模型。
 * 断言两件事：请求体确实带了 stream 相关字段；流式解析结果与回调顺序正确。
 */
class OpenAiCompatibleClientStreamTest {

    private static final String BASE_URL = "http://llm.test";
    private static final String SSE_BODY = """
            data: {"model":"stream-model","choices":[{"delta":{"role":"assistant","content":""},"finish_reason":null}]}

            data: {"model":"stream-model","choices":[{"delta":{"content":"CPU "},"finish_reason":null}]}

            data: {"model":"stream-model","choices":[{"delta":{"content":"95%"},"finish_reason":null}]}

            data: {"model":"stream-model","choices":[{"delta":{},"finish_reason":"stop"}]}

            data: {"choices":[],"usage":{"prompt_tokens":10,"completion_tokens":20,"total_tokens":30}}

            data: [DONE]

            """;

    private LlmProperties properties;
    private MockRestServiceServer server;
    private OpenAiCompatibleClient client;

    @BeforeEach
    void setUp() {
        properties = new LlmProperties();
        properties.setEnabled(true);
        properties.setBaseUrl(BASE_URL);
        properties.setModel("configured-model");
        properties.setStreamEnabled(true);
        properties.setStreamIncludeUsage(true);

        RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
        server = MockRestServiceServer.bindTo(builder).build();
        client = new OpenAiCompatibleClient(builder.build(), properties, new ObjectMapper());
    }

    @Test
    void streamChat_sendsStreamFlagAndAggregatesResponse() {
        server.expect(requestTo(BASE_URL + "/chat/completions"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.stream").value(true))
                .andExpect(jsonPath("$.stream_options.include_usage").value(true))
                .andRespond(withSuccess(SSE_BODY, MediaType.TEXT_EVENT_STREAM));

        List<String> deltas = new ArrayList<>();
        LlmResponse response = client.streamChat(request(), deltas::add);

        server.verify();
        assertEquals("CPU 95%", response.getContent());
        assertEquals("stream-model", response.getModel());
        assertEquals("stop", response.getFinishReason());
        assertNotNull(response.getUsage());
        assertEquals(30, response.getUsage().getTotalTokens());
        assertEquals(List.of("CPU ", "95%"), deltas);
    }

    @Test
    void streamChat_includeUsageDisabled_omitsStreamOptions() {
        properties.setStreamIncludeUsage(false);
        server.expect(requestTo(BASE_URL + "/chat/completions"))
                .andExpect(jsonPath("$.stream").value(true))
                .andExpect(jsonPath("$.stream_options").doesNotExist())
                .andRespond(withSuccess(SSE_BODY, MediaType.TEXT_EVENT_STREAM));

        client.streamChat(request(), delta -> {
        });

        server.verify();
    }

    @Test
    void streamChat_errorStatus_throwsLlmException() {
        server.expect(requestTo(BASE_URL + "/chat/completions"))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        LlmException e = assertThrows(LlmException.class,
                () -> client.streamChat(request(), delta -> {
                }));
        assertTrue(e.getMessage().contains("500"), "错误信息要带上状态码，便于排查");
    }

    @Test
    void chat_stillWorksAfterBodyRefactor() {
        String body = """
                {"model":"plain","choices":[{"message":{"content":"ok"},"finish_reason":"stop"}],"usage":{"prompt_tokens":1,"completion_tokens":2,"total_tokens":3}}
                """;
        server.expect(requestTo(BASE_URL + "/chat/completions"))
                .andExpect(jsonPath("$.stream").doesNotExist())
                .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

        LlmResponse response = client.chat(request());

        server.verify();
        assertEquals("ok", response.getContent());
        assertEquals(3, response.getUsage().getTotalTokens());
    }

    private LlmRequest request() {
        return LlmRequest.builder()
                .messages(List.of(LlmMessage.user("你好")))
                .temperature(0.0D)
                .maxTokens(64)
                .jsonMode(false)
                .build();
    }
}
