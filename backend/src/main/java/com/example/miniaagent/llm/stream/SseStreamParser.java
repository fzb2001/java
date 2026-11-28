package com.example.miniaagent.llm.stream;

import com.example.miniaagent.llm.LlmException;
import com.example.miniaagent.llm.LlmResponse;
import com.example.miniaagent.llm.LlmStreamHandler;
import com.example.miniaagent.llm.LlmToolCall;
import com.example.miniaagent.llm.LlmUsage;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;

/**
 * OpenAI 兼容端点的 SSE 流式响应解析器
 * <p>
 * 单独抽成不依赖网络的纯解析类，是为了让流式逻辑可被单测覆盖：
 * 传入任意 {@link Reader} 即可，不需要起 HTTP 服务。
 * <p>
 * 需要容忍的现实差异（都在测试里固定下来）：
 * <ul>
 *   <li><b>没有 {@code [DONE]}</b>：Ollama 的 OpenAI 兼容端点通常只发 finish_reason 就结束，
 *       不能依赖 {@code [DONE]} 判断终止</li>
 *   <li><b>usage-only 帧</b>：开启 {@code stream_options.include_usage} 后，末尾会多一帧
 *       {@code choices: []}，只带 usage</li>
 *   <li><b>空 content</b>：角色帧与结束帧会带 {@code content: ""}，不能当成有效增量</li>
 *   <li><b>注释/心跳行</b>：以 {@code :} 开头</li>
 *   <li><b>CRLF、BOM、{@code data:} 后无空格</b>：部分网关会这样</li>
 *   <li><b>服务端忽略 stream:true</b>：直接返回整段 JSON，此时退化为非流式解析</li>
 * </ul>
 */
@Slf4j
public class SseStreamParser {

    private static final String DATA_PREFIX = "data:";
    private static final String DONE_MARK = "[DONE]";
    private static final char BOM = '\uFEFF';

    /**
     * 异常消息里回显原始响应的长度上限
     */
    private static final int RAW_ECHO_LIMIT = 300;

    /**
     * 流被提前结束时使用的 finishReason，调用方据此判断「回答可能不完整」
     */
    public static final String FINISH_INTERRUPTED = "interrupted";

    private final ObjectMapper objectMapper;
    private final String defaultModel;

    public SseStreamParser(ObjectMapper objectMapper, String defaultModel) {
        this.objectMapper = objectMapper;
        this.defaultModel = defaultModel;
    }

    /**
     * 解析流式响应，边读边回调
     *
     * @param reader  响应体
     * @param handler 增量回调
     * @return 聚合后的响应（content 为全部增量拼接）
     */
    public LlmResponse parse(Reader reader, LlmStreamHandler handler) {
        BufferedReader bufferedReader = reader instanceof BufferedReader br
                ? br
                : new BufferedReader(reader);
        Accumulator acc = new Accumulator();

        String firstLine = readFirstMeaningfulLine(bufferedReader);
        if (firstLine == null) {
            throw new LlmException("LLM 流式响应为空");
        }

        // 兜底：端点忽略了 stream=true，直接返回整段 JSON（中转网关、配错端点都可能这样）
        if (!isSseField(firstLine)) {
            String raw = firstLine + "\n" + readAll(bufferedReader);
            LlmResponse full = parseFull(raw);
            if (StringUtils.hasText(full.getContent())) {
                handler.onContent(full.getContent());
            }
            if (full.getUsage() != null) {
                handler.onUsage(full.getUsage());
            }
            if (StringUtils.hasText(full.getModel())) {
                handler.onModel(full.getModel());
            }
            return full;
        }

        try {
            handleLine(firstLine, acc, handler);
            String line;
            while (!acc.cancelled && (line = bufferedReader.readLine()) != null) {
                handleLine(stripCr(line), acc, handler);
            }
            // 最后一帧可能没有结尾空行
            flushFrame(acc, handler);
        } catch (IOException e) {
            throw new LlmException("LLM 流式读取失败: " + e.getMessage(), e);
        }

        String finishReason = acc.finishReason;
        if (finishReason == null && !acc.done && acc.hasContent()) {
            // 既没收到 [DONE] 也没收到 finish_reason，却已经输出了内容：视为被截断
            finishReason = FINISH_INTERRUPTED;
            log.debug("LLM 流式响应未给出结束标记，按中断处理（已聚合 {} 字符）", acc.content.length());
        }

        return LlmResponse.builder()
                .content(acc.content.toString())
                .model(StringUtils.hasText(acc.model) ? acc.model : defaultModel)
                .finishReason(finishReason)
                .usage(acc.usage)
                .build();
    }

    /**
     * 解析非流式的完整响应
     *
     * @param raw 响应原文
     * @return 完整响应
     */
    public LlmResponse parseFull(String raw) {
        if (!StringUtils.hasText(raw)) {
            throw new LlmException("LLM 返回内容为空");
        }
        try {
            JsonNode root = objectMapper.readTree(raw);
            JsonNode choice = root.path("choices").path(0);
            JsonNode message = choice.path("message");
            String content = message.path("content").asText(null);
            List<LlmToolCall> toolCalls = parseToolCalls(message.path("tool_calls"));
            if (!StringUtils.hasText(content) && toolCalls.isEmpty()) {
                // 带上现场：推理模型常把 token 预算耗在 reasoning_content 上导致 content 为空，
                // finish_reason=length 与 reasoning 长度是判断这一点的唯一依据
                throw new LlmException("LLM 返回内容为空（finish_reason="
                        + choice.path("finish_reason").asText("null")
                        + ", reasoning_len=" + message.path("reasoning_content").asText("").length()
                        + "）；原始响应: " + echo(raw));
            }
            // 工具调用轮次允许 content 为空：模型只发起调用，不附带文本
            return LlmResponse.builder()
                    .content(content == null ? "" : content)
                    .model(root.path("model").asText(defaultModel))
                    .finishReason(choice.path("finish_reason").asText(null))
                    .usage(parseUsage(root))
                    .toolCalls(toolCalls)
                    .build();
        } catch (LlmException e) {
            throw e;
        } catch (Exception e) {
            throw new LlmException("LLM 响应解析失败: " + e.getMessage() + "；原始响应: " + echo(raw), e);
        }
    }

    /**
     * 解析 {@code message.tool_calls}
     * <p>
     * 容忍缺 id 的端点（少数网关会省略）：缺失时生成稳定占位 ID，
     * 否则回灌结果时无法与调用配对，模型会认为「工具没被调用过」而重复调用。
     */
    private List<LlmToolCall> parseToolCalls(JsonNode node) {
        if (node == null || !node.isArray() || node.isEmpty()) {
            return List.of();
        }
        List<LlmToolCall> calls = new ArrayList<>(node.size());
        int index = 0;
        for (JsonNode item : node) {
            JsonNode function = item.path("function");
            String name = function.path("name").asText(null);
            if (!StringUtils.hasText(name)) {
                log.warn("跳过没有函数名的 tool_call: {}", abbreviate(item.toString()));
                continue;
            }
            String id = item.path("id").asText(null);
            if (!StringUtils.hasText(id)) {
                id = "call_" + index;
            }
            calls.add(new LlmToolCall(id, name, function.path("arguments").asText("{}")));
            index++;
        }
        return calls;
    }

    private String echo(String raw) {
        if (raw == null) {
            return "<null>";
        }
        String compact = raw.replaceAll("\\s+", " ").trim();
        return compact.length() <= RAW_ECHO_LIMIT
                ? compact
                : compact.substring(0, RAW_ECHO_LIMIT) + "...";
    }

    /**
     * 处理一行 SSE 文本
     */
    private void handleLine(String line, Accumulator acc, LlmStreamHandler handler) {
        if (handler.isCancelled()) {
            acc.cancelled = true;
            return;
        }
        if (line.isEmpty()) {
            flushFrame(acc, handler);
            return;
        }
        // 注释 / 心跳（": ping"），规范要求忽略
        if (line.charAt(0) == ':') {
            return;
        }
        if (!line.startsWith(DATA_PREFIX)) {
            // event: / id: / retry: 对本次解析无意义
            return;
        }
        String chunk = line.substring(DATA_PREFIX.length());
        if (!chunk.isEmpty() && chunk.charAt(0) == ' ') {
            chunk = chunk.substring(1);
        }
        if (acc.pendingData.length() > 0) {
            // 规范允许多行 data，用换行拼接
            acc.pendingData.append('\n');
        }
        acc.pendingData.append(chunk);
    }

    /**
     * 一个事件结束：解析累积的 data 并派发
     */
    private void flushFrame(Accumulator acc, LlmStreamHandler handler) {
        if (acc.pendingData.length() == 0) {
            return;
        }
        String data = acc.pendingData.toString().trim();
        acc.pendingData.setLength(0);
        if (data.isEmpty() || DONE_MARK.equals(data)) {
            acc.done = true;
            return;
        }

        JsonNode node;
        try {
            node = objectMapper.readTree(data);
        } catch (Exception e) {
            // 单帧坏掉不该毁掉整段回答，记录后跳过
            log.warn("跳过无法解析的流式帧: {}", abbreviate(data));
            return;
        }

        JsonNode error = node.path("error");
        if (!error.isMissingNode() && !error.isNull()) {
            throw new LlmException("LLM 流式返回错误: " + abbreviate(error.toString()));
        }

        String model = node.path("model").asText(null);
        if (StringUtils.hasText(model)) {
            acc.model = model;
            handler.onModel(model);
        }

        LlmUsage usage = parseUsage(node);
        if (usage != null) {
            acc.usage = usage;
            handler.onUsage(usage);
        }

        JsonNode choices = node.path("choices");
        if (!choices.isArray() || choices.isEmpty()) {
            // usage-only 帧
            return;
        }
        JsonNode choice = choices.path(0);

        JsonNode deltaContent = choice.path("delta").path("content");
        if (!deltaContent.isMissingNode() && !deltaContent.isNull()) {
            String text = deltaContent.asText("");
            if (!text.isEmpty()) {
                acc.content.append(text);
                handler.onContent(text);
            }
        }

        String finishReason = choice.path("finish_reason").asText(null);
        if (StringUtils.hasText(finishReason)) {
            acc.finishReason = finishReason;
        }
    }

    private LlmUsage parseUsage(JsonNode root) {
        JsonNode usageNode = root.path("usage");
        // 必须是对象：个别端点会把 usage 显式写成 null，此时应当保持 null 而不是伪造 0
        if (!usageNode.isObject()) {
            return null;
        }
        return LlmUsage.builder()
                .promptTokens(usageNode.path("prompt_tokens").asInt(0))
                .completionTokens(usageNode.path("completion_tokens").asInt(0))
                .totalTokens(usageNode.path("total_tokens").asInt(0))
                .build();
    }

    /**
     * 读第一个非空行（顺带去掉 BOM 与行尾 CR）
     *
     * @return 首个有效行；只有空行时返回 null
     */
    private String readFirstMeaningfulLine(BufferedReader reader) {
        try {
            String line;
            boolean first = true;
            while ((line = reader.readLine()) != null) {
                if (first) {
                    line = stripBom(line);
                    first = false;
                }
                line = stripCr(line);
                if (!line.isEmpty()) {
                    return line;
                }
            }
            return null;
        } catch (IOException e) {
            throw new LlmException("LLM 流式读取失败: " + e.getMessage(), e);
        }
    }

    private String readAll(BufferedReader reader) {
        StringBuilder sb = new StringBuilder();
        try {
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append('\n');
            }
        } catch (IOException e) {
            throw new LlmException("LLM 响应读取失败: " + e.getMessage(), e);
        }
        return sb.toString();
    }

    /**
     * 判断一行是否是 SSE 字段行；用于识别「端点忽略了 stream=true」的整体 JSON 响应
     */
    private boolean isSseField(String line) {
        return line.startsWith(DATA_PREFIX)
                || line.startsWith("event:")
                || line.startsWith("id:")
                || line.startsWith("retry:")
                || line.charAt(0) == ':';
    }

    private String stripBom(String line) {
        if (!line.isEmpty() && line.charAt(0) == BOM) {
            return line.substring(1);
        }
        return line;
    }

    private String stripCr(String line) {
        if (!line.isEmpty() && line.charAt(line.length() - 1) == '\r') {
            return line.substring(0, line.length() - 1);
        }
        return line;
    }

    private String abbreviate(String text) {
        if (text == null) {
            return "";
        }
        return text.length() <= 200 ? text : text.substring(0, 200) + "...";
    }

    /**
     * 解析过程中的累积状态
     */
    private static final class Accumulator {

        private final StringBuilder content = new StringBuilder();
        private final StringBuilder pendingData = new StringBuilder();
        private String model;
        private String finishReason;
        private LlmUsage usage;
        private boolean done;
        private boolean cancelled;

        private boolean hasContent() {
            return content.length() > 0;
        }
    }
}
