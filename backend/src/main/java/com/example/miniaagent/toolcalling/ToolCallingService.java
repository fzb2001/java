package com.example.miniaagent.toolcalling;

import com.example.miniaagent.context.ContextWindow;
import com.example.miniaagent.context.ContextWindowRequest;
import com.example.miniaagent.context.ContextWindowResult;
import com.example.miniaagent.llm.LlmClient;
import com.example.miniaagent.llm.LlmMessage;
import com.example.miniaagent.llm.LlmResponse;
import com.example.miniaagent.llm.ToolCall;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Tool Calling 协调层（Phase 5 临时业务协调层，不抽象成 Runtime）
 * <p>
 * 流程：准备 Context → 获取 ToolDefinition → 调用 LLM → 判断 Tool Call →
 * 构造 ToolRequest → 执行 Tool → 把 ToolResult 加回消息 → 再次调用 LLM → 返回最终结果。
 * <p>
 * V1：只支持一次 Tool Call 轮次（LLM → Tool → LLM → Answer），不处理多轮 / 多 Tool 选择。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ToolCallingService {

    private final LlmClient llmClient;
    private final ToolRegistry toolRegistry;
    private final ToolExecutor toolExecutor;
    private final ContextWindow contextWindow;
    private final ObjectMapper objectMapper;

    /**
     * 同步执行 Tool Calling，返回最终 LLM 响应（文本回答或…最终文本）
     *
     * @param model         模型标识（可为空，使用默认模型）
     * @param conversationId 会话 ID（可为空）
     * @param systemPrompt   系统提示词
     * @param userInput      当前用户输入
     * @return 最终 LLM 响应
     */
    public LlmResponse chat(String model, String conversationId, String systemPrompt, String userInput) {
        List<LlmMessage> messages = buildMessages(conversationId, systemPrompt, userInput);
        List<ToolDefinition> definitions = toolRegistry.getDefinitions();

        LlmResponse response = llmClient.chat(model, messages, definitions);
        if (!response.hasToolCalls()) {
            return response;
        }

        // 执行 Tool Call，把 ToolCall + ToolResult 加回消息
        for (ToolCall toolCall : response.toolCalls()) {
            executeAndAppend(messages, toolCall);
        }

        // 再次调用 LLM 生成最终回答
        return llmClient.chat(model, messages, definitions);
    }

    /**
     * 流式执行 Tool Calling：内容片段实时回调（含最终回答）
     * <p>
     * 第一次 LLM 调用若返回 Tool Call，则执行工具后再次调用 LLM 并流式输出最终回答。
     *
     * @param model         模型标识（可为空）
     * @param conversationId 会话 ID（可为空）
     * @param systemPrompt   系统提示词
     * @param userInput      当前用户输入
     * @param onContent      内容片段回调
     */
    public void chatStreaming(String model, String conversationId, String systemPrompt, String userInput,
                              Consumer<String> onContent) {
        List<LlmMessage> messages = buildMessages(conversationId, systemPrompt, userInput);
        List<ToolDefinition> definitions = toolRegistry.getDefinitions();
        streamRound(model, messages, definitions, onContent);
    }

    /**
     * 流式对话一轮：流式输出内容；若 LLM 返回 Tool Call，执行后递归再调一轮
     */
    private void streamRound(String model, List<LlmMessage> messages,
                             List<ToolDefinition> definitions, Consumer<String> onContent) {
        llmClient.streamChat(model, messages, definitions, onContent, toolCalls -> {
            if (toolCalls == null || toolCalls.isEmpty()) {
                return; // 无 Tool Call，内容已实时输出
            }
            // V1：执行本轮所有 Tool Call（单轮），把结果加回消息后再次调用 LLM
            for (ToolCall toolCall : toolCalls) {
                executeAndAppend(messages, toolCall);
            }
            streamRound(model, messages, definitions, onContent);
        });
    }

    /**
     * 执行单个 Tool Call，并把 ToolCall 消息 + ToolResult 消息追加到 messages
     */
    private void executeAndAppend(List<LlmMessage> messages, ToolCall toolCall) {
        ToolRequest request = convert(toolCall);
        ToolResult result = toolExecutor.execute(request);
        log.info("Tool[{}] result status={}", toolCall.getToolCode(), result.getStatus());

        messages.add(LlmMessage.assistantWithToolCalls(List.of(toolCall)));
        messages.add(LlmMessage.tool(toolCall.getId(), resultToText(result)));
    }

    /**
     * 构建本轮 LLM 上下文消息（System Prompt → Summary → 最近历史 → 当前输入）
     */
    private List<LlmMessage> buildMessages(String conversationId, String systemPrompt, String userInput) {
        ContextWindowResult ctx = contextWindow.build(
                new ContextWindowRequest(conversationId, systemPrompt, userInput));
        return LlmMessage.fromContext(
                ctx.systemPrompt(), ctx.conversationSummary(), ctx.historyMessages(), ctx.currentUserInput());
    }

    /**
     * ToolCall（arguments 为 JSON 字符串）→ ToolRequest（arguments 为 Map）
     */
    private ToolRequest convert(ToolCall toolCall) {
        Map<String, Object> args;
        try {
            args = objectMapper.readValue(toolCall.getArguments(), new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception e) {
            log.warn("Tool call arguments parse failed: {}", toolCall.getArguments());
            args = Map.of();
        }
        return new ToolRequest(toolCall.getToolCode(), args);
    }

    /**
     * ToolResult → 文本（作为 tool 角色消息内容）
     */
    private String resultToText(ToolResult result) {
        if (result.getStatus() == ToolResultStatus.SUCCESS) {
            try {
                return objectMapper.writeValueAsString(result.getResult());
            } catch (Exception e) {
                return String.valueOf(result.getResult());
            }
        }
        return "ERROR: " + result.getResult();
    }
}
