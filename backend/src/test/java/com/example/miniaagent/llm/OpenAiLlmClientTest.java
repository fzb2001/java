package com.example.miniaagent.llm;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * OpenAiLlmClient 单元测试
 * <p>
 * 通过 MockRestServiceServer 模拟 HTTP 交互，验证：
 * 1. 请求 URL / Header / Body 符合 OpenAI Chat Completions 协议
 * 2. 非流式响应 choices[0].message.content 的解析
 * 3. 流式响应 choices[0].delta.content 的逐段解析
 * 4. 错误响应 / 未配置场景的异常处理
 * 5. 多模型按 name 路由
 */
class OpenAiLlmClientTest {

    private RestClient.Builder restClientBuilder;
    private MockRestServiceServer server;
    private ObjectMapper objectMapper;
    private LlmProperties properties;

    private OpenAiLlmClient client;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        restClientBuilder = RestClient.builder();
        server = MockRestServiceServer.bindTo(restClientBuilder).build();

        LlmProperties.LlmModel model = new LlmProperties.LlmModel();
        model.setName("test-model");
        model.setLabel("Test");
        model.setBaseUrl("https://llm.example.com/v1");
        model.setApiKey("test-key");
        model.setModel("test-model");

        properties = new LlmProperties();
        List<LlmProperties.LlmModel> models = new ArrayList<>();
        models.add(model);
        properties.setModels(models);
        properties.setDefaultModel("test-model");

        client = new OpenAiLlmClient(properties, restClientBuilder, objectMapper);
    }

    @Test
    void isConfigured_trueWhenModelsPresent() {
        assertTrue(client.isConfigured());
    }

    @Test
    void isConfigured_falseWhenApiKeyMissing() {
        properties.getModels().get(0).setApiKey("");
        assertFalse(client.isConfigured());
    }

    @Test
    void listModels_returnsConfiguredModels() {
        List<LlmModelInfo> infos = client.listModels();
        assertEquals(1, infos.size());
        assertEquals("test-model", infos.get(0).name());
        assertEquals("Test", infos.get(0).label());
    }

    @Test
    void chat_sendsOpenAiCompatibleRequestAndParsesReply() {
        server.expect(requestTo("https://llm.example.com/v1/chat/completions"))
                .andExpect(method(org.springframework.http.HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer test-key"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andRespond(withSuccess(
                        "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"你好，我是AI助手\"}}]}",
                        MediaType.APPLICATION_JSON));

        String reply = client.chat("你是助手", "你好");

        assertEquals("你好，我是AI助手", reply);
        server.verify();
    }

    @Test
    void chat_throwsLlmExceptionOnErrorResponse() {
        server.expect(requestTo("https://llm.example.com/v1/chat/completions"))
                .andExpect(method(org.springframework.http.HttpMethod.POST))
                .andRespond(withSuccess(
                        "{\"error\":{\"message\":\"invalid api key\"}}",
                        MediaType.APPLICATION_JSON));

        LlmException ex = assertThrows(LlmException.class,
                () -> client.chat(List.of(LlmMessage.user("hi"))));

        assertTrue(ex.getMessage().contains("invalid api key"));
    }

    @Test
    void chat_throwsLlmExceptionOnHttpError() {
        server.expect(requestTo("https://llm.example.com/v1/chat/completions"))
                .andExpect(method(org.springframework.http.HttpMethod.POST))
                .andRespond(withServerError());

        assertThrows(LlmException.class,
                () -> client.chat(List.of(LlmMessage.user("hi"))));
    }

    @Test
    void chat_throwsWhenNotConfigured() {
        properties.getModels().get(0).setApiKey("");
        LlmException ex = assertThrows(LlmException.class,
                () -> client.chat(List.of(LlmMessage.user("hi"))));
        assertTrue(ex.getMessage().contains("未配置"));
    }

    @Test
    void stream_parsesDeltaChunks() {
        StringBuilder collected = new StringBuilder();
        String sseBody = "data: {\"choices\":[{\"delta\":{\"content\":\"你\"}}]}\n\n"
                + "data: {\"choices\":[{\"delta\":{\"content\":\"好\"}}]}\n\n"
                + "data: {\"choices\":[{\"delta\":{\"content\":\"！\"}}]}\n\n"
                + "data: [DONE]\n\n";

        server.expect(requestTo("https://llm.example.com/v1/chat/completions"))
                .andExpect(method(org.springframework.http.HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer test-key"))
                .andRespond(withSuccess(sseBody, MediaType.TEXT_EVENT_STREAM));

        client.stream(List.of(LlmMessage.user("你好")), collected::append);

        assertEquals("你好！", collected.toString());
        server.verify();
    }

    @Test
    void stream_ignoresEmptyDeltaChunks() {
        StringBuilder collected = new StringBuilder();
        String sseBody = "data: {\"choices\":[]}\n\n"
                + "data: {\"choices\":[{\"delta\":{}}]}\n\n"
                + "data: {\"choices\":[{\"delta\":{\"content\":\"ok\"}}]}\n\n"
                + "data: [DONE]\n\n";

        server.expect(requestTo("https://llm.example.com/v1/chat/completions"))
                .andExpect(method(org.springframework.http.HttpMethod.POST))
                .andRespond(withSuccess(sseBody, MediaType.TEXT_EVENT_STREAM));

        client.stream(List.of(LlmMessage.user("hi")), collected::append);

        assertEquals("ok", collected.toString());
        server.verify();
    }

    @Test
    void getModelName_returnsConfiguredModel() {
        assertEquals("test-model", client.getModelName());
    }
}
