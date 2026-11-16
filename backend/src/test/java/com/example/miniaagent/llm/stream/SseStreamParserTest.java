package com.example.miniaagent.llm.stream;

import com.example.miniaagent.llm.LlmException;
import com.example.miniaagent.llm.LlmResponse;
import com.example.miniaagent.llm.LlmStreamHandler;
import com.example.miniaagent.llm.LlmUsage;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 流式帧解析器单测
 * <p>
 * 全部用 {@link StringReader} 喂文本，不依赖网络。覆盖的是各厂商真实差异，
 * 这些差异在联调时都踩过或极易踩到。
 */
class SseStreamParserTest {

    private final SseStreamParser parser = new SseStreamParser(new ObjectMapper(), "default-model");

    @Test
    void parse_normalStream_accumulatesAndNotifies() {
        Recorder recorder = new Recorder();
        String body = """
                data: {"model":"m1","choices":[{"delta":{"role":"assistant","content":""},"finish_reason":null}]}

                data: {"model":"m1","choices":[{"delta":{"content":"CPU "},"finish_reason":null}]}

                data: {"model":"m1","choices":[{"delta":{"content":"95%"},"finish_reason":null}]}

                data: {"model":"m1","choices":[{"delta":{},"finish_reason":"stop"}]}

                data: [DONE]

                """;

        LlmResponse response = parser.parse(new StringReader(body), recorder);

        assertEquals("CPU 95%", response.getContent());
        assertEquals("m1", response.getModel());
        assertEquals("stop", response.getFinishReason());
        assertEquals(List.of("CPU ", "95%"), recorder.deltas, "空增量不应回调");
    }

    @Test
    void parse_ollamaStyle_noDoneMark_isNotTreatedAsInterrupted() {
        // Ollama 的 OpenAI 兼容端点通常不发 [DONE]，只给 finish_reason
        String body = """
                data: {"choices":[{"delta":{"content":"你好"},"finish_reason":null}]}

                data: {"choices":[{"delta":{},"finish_reason":"stop"}]}

                """;

        LlmResponse response = parser.parse(new StringReader(body), new Recorder());

        assertEquals("你好", response.getContent());
        assertEquals("stop", response.getFinishReason(), "有 finish_reason 就不该判为中断");
    }

    @Test
    void parse_noDoneAndNoFinishReason_marksInterrupted() {
        String body = """
                data: {"choices":[{"delta":{"content":"半截"}}]}

                """;

        LlmResponse response = parser.parse(new StringReader(body), new Recorder());

        assertEquals("半截", response.getContent());
        assertEquals(SseStreamParser.FINISH_INTERRUPTED, response.getFinishReason());
    }

    @Test
    void parse_doneMarkOnly_finishReasonStaysNullButNotInterrupted() {
        String body = """
                data: {"choices":[{"delta":{"content":"ok"}}]}

                data: [DONE]

                """;

        LlmResponse response = parser.parse(new StringReader(body), new Recorder());

        assertEquals("ok", response.getContent());
        assertNull(response.getFinishReason(), "收到 [DONE] 说明是正常结束，不该伪造 finishReason");
    }

    @Test
    void parse_usageOnlyFrame_isCapturedWithoutContent() {
        Recorder recorder = new Recorder();
        String body = """
                data: {"choices":[{"delta":{"content":"报告"}}]}

                data: {"choices":[],"usage":{"prompt_tokens":12,"completion_tokens":34,"total_tokens":46}}

                data: [DONE]

                """;

        LlmResponse response = parser.parse(new StringReader(body), recorder);

        assertEquals("报告", response.getContent());
        assertNotNull(response.getUsage());
        assertEquals(46, response.getUsage().getTotalTokens());
        assertEquals(46, recorder.usages.get(0).getTotalTokens());
    }

    @Test
    void parse_nullUsage_staysNullInsteadOfZero() {
        String body = """
                data: {"choices":[{"delta":{"content":"x"}}],"usage":null}

                """;

        LlmResponse response = parser.parse(new StringReader(body), new Recorder());

        assertNull(response.getUsage(), "usage 为 null 时不能伪造成 0");
    }

    @Test
    void parse_ignoresCommentsHeartbeatAndUnknownFields() {
        String body = """
                : ping

                event: message

                id: 7

                data: {"choices":[{"delta":{"content":"a"}}]}

                """;

        LlmResponse response = parser.parse(new StringReader(body), new Recorder());

        assertEquals("a", response.getContent());
    }

    @Test
    void parse_handlesCrlfAndDataWithoutSpace() {
        String body = "data:{\"choices\":[{\"delta\":{\"content\":\"a\"}}]}\r\n\r\n"
                + "data:{\"choices\":[{\"delta\":{\"content\":\"b\"}}]}\r\n\r\n";

        LlmResponse response = parser.parse(new StringReader(body), new Recorder());

        assertEquals("ab", response.getContent());
    }

    @Test
    void parse_errorFrame_throws() {
        String body = """
                data: {"error":{"message":"quota exceeded"}}

                """;

        LlmException e = assertThrows(LlmException.class,
                () -> parser.parse(new StringReader(body), new Recorder()));
        assertTrue(e.getMessage().contains("quota exceeded"));
    }

    @Test
    void parse_brokenFrameSkippedFollowingFrameStillWorks() {
        String body = """
                data: {not-json}

                data: {"choices":[{"delta":{"content":"ok"}}]}

                """;

        LlmResponse response = parser.parse(new StringReader(body), new Recorder());

        assertEquals("ok", response.getContent(), "单帧坏掉不应毁掉整段回答");
    }

    @Test
    void parse_serverIgnoringStreamFlag_fallsBackToFullJson() {
        // 网关忽略 stream:true，直接返回整段（非 SSE）JSON
        String body = """
                {"model":"plain-model","choices":[{"message":{"content":"完整回答"},"finish_reason":"stop"}],"usage":{"prompt_tokens":1,"completion_tokens":2,"total_tokens":3}}
                """;

        Recorder recorder = new Recorder();
        LlmResponse response = parser.parse(new StringReader(body), recorder);

        assertEquals("完整回答", response.getContent());
        assertEquals("plain-model", response.getModel());
        assertEquals(3, response.getUsage().getTotalTokens());
        assertEquals(List.of("完整回答"), recorder.deltas, "兜底路径也要把内容回调出去，前端才能显示");
    }

    @Test
    void parse_cancelled_stopsAndKeepsPartialContent() {
        List<String> received = new ArrayList<>();
        LlmStreamHandler cancelling = new LlmStreamHandler() {
            @Override
            public void onContent(String delta) {
                received.add(delta);
            }

            @Override
            public boolean isCancelled() {
                return !received.isEmpty();
            }
        };

        String body = """
                data: {"choices":[{"delta":{"content":"第一段"}}]}

                data: {"choices":[{"delta":{"content":"第二段"}}]}

                """;

        LlmResponse response = parser.parse(new StringReader(body), cancelling);

        assertEquals("第一段", response.getContent(), "取消后不应继续累加");
        assertEquals(1, received.size());
    }

    @Test
    void parse_emptyBody_throws() {
        assertThrows(LlmException.class, () -> parser.parse(new StringReader("\n\n"), new Recorder()));
    }

    @Test
    void parseFull_normalResponse() {
        String raw = """
                {"model":"m2","choices":[{"message":{"content":"答案"},"finish_reason":"stop"}],"usage":{"prompt_tokens":5,"completion_tokens":7,"total_tokens":12}}
                """;

        LlmResponse response = parser.parseFull(raw);

        assertEquals("答案", response.getContent());
        assertEquals("m2", response.getModel());
        assertEquals("stop", response.getFinishReason());
        assertEquals(12, response.getUsage().getTotalTokens());
    }

    @Test
    void parseFull_emptyContent_throws() {
        assertThrows(LlmException.class, () -> parser.parseFull("{\"choices\":[{\"message\":{}}]}"));
    }

    @Test
    void parseFull_blankRaw_throws() {
        assertThrows(LlmException.class, () -> parser.parseFull(" "));
    }

    @Test
    void parse_bomPrefixedBody_isHandled() {
        String body = "\uFEFFdata: {\"choices\":[{\"delta\":{\"content\":\"bom\"}}]}\n\n";

        LlmResponse response = parser.parse(new StringReader(body), new Recorder());

        assertEquals("bom", response.getContent());
        assertFalse(response.getContent().contains("\uFEFF"));
    }

    /**
     * 记录回调顺序的测试替身
     */
    private static class Recorder implements LlmStreamHandler {

        private final List<String> deltas = new ArrayList<>();
        private final List<LlmUsage> usages = new ArrayList<>();

        @Override
        public void onContent(String delta) {
            deltas.add(delta);
        }

        @Override
        public void onUsage(LlmUsage usage) {
            usages.add(usage);
        }
    }
}
