package com.example.miniaagent.llm.api.controller;

import com.example.miniaagent.common.exception.BusinessException;
import com.example.miniaagent.common.response.R;
import com.example.miniaagent.llm.LlmClient;
import com.example.miniaagent.llm.LlmModelInfo;
import com.example.miniaagent.llm.LlmResponse;
import com.example.miniaagent.llm.api.dto.LlmChatRequest;
import com.example.miniaagent.memory.ConversationMemory;
import com.example.miniaagent.memory.SummaryService;
import com.example.miniaagent.toolcalling.ToolCallingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.task.TaskExecutor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * LLM 对话控制器
 * <p>
 * 提供与后端其它模块解耦的纯对话入口，不依赖 Agent 与数据库，
 * 便于快速验证大模型是否跑通（拿到 API Key 后可直接 curl 测试）。
 * <p>
 * 请求示例：
 * <pre>
 * POST /api/llm/chat
 * { "userInput": "你好，介绍一下你自己", "systemPrompt": "你是一个 AI 助手" }
 * </pre>
 */
@Slf4j
@RestController
@RequestMapping("/api/llm")
@RequiredArgsConstructor
public class LlmController {

    private final LlmClient llmClient;
    private final TaskExecutor taskExecutor;
    private final ConversationMemory memory;
    private final SummaryService summaryService;
    private final ToolCallingService toolCallingService;

    /**
     * 列出当前可用的模型（供前端模型选择器使用）
     *
     * @return 可用模型列表
     */
    @GetMapping("/models")
    public R<List<LlmModelInfo>> models() {
        return R.success(llmClient.listModels());
    }

    /**
     * 对话接口：用户输入 -> 大模型 -> 回复文本。
     * 提供 conversationId 时启用多轮记忆（同一会话历史被 LLM 感知）。
     *
     * @param request 对话请求
     * @return 包含回复文本的响应
     */
    @PostMapping("/chat")
    public R<Map<String, Object>> chat(@RequestBody LlmChatRequest request) {
        if (request == null || request.getUserInput() == null || request.getUserInput().isBlank()) {
            return R.error("userInput 不能为空");
        }
        if (!llmClient.isConfigured()) {
            return R.error("LLM 未配置：请在 application.yml 的 mini-agent.llm.models 中配置");
        }

        String conversationId = request.getConversationId();
        boolean withMemory = conversationId != null && !conversationId.isBlank();
        String userInput = request.getUserInput();

        if (withMemory) {
            memory.addUserMessage(conversationId, userInput);
        }

        // Tool Calling：LLM → (可选 Tool) → LLM → 最终回答
        LlmResponse response = toolCallingService.chat(
                request.getModel(), conversationId, request.getSystemPrompt(), userInput);
        String reply = response.content() == null ? "" : response.content();

        if (withMemory) {
            memory.addAssistantMessage(conversationId, reply);
            // 异步触发增量摘要（不阻塞本次对话）
            summaryService.maybeTrigger(conversationId);
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("reply", reply);
        data.put("model", llmClient.getModelName());
        return R.success(data);
    }

    /**
     * 流式对话接口：以 SSE 形式实时返回模型回复片段。
     * 提供 conversationId 时启用多轮记忆。
     * <p>
     * 每个内容片段作为一个 {@code data: <片段>} 事件下发，结束时发送 {@code data: [DONE]}。
     *
     * @param request 对话请求
     * @return SSE 事件流
     */
    @PostMapping("/chat/stream")
    public SseEmitter stream(@RequestBody LlmChatRequest request) {
        if (request == null || request.getUserInput() == null || request.getUserInput().isBlank()) {
            throw new BusinessException("userInput 不能为空");
        }
        if (!llmClient.isConfigured()) {
            throw new BusinessException("LLM 未配置：请在 application.yml 的 mini-agent.llm.models 中配置");
        }

        String conversationId = request.getConversationId();
        boolean withMemory = conversationId != null && !conversationId.isBlank();
        String userInput = request.getUserInput();

        if (withMemory) {
            memory.addUserMessage(conversationId, userInput);
        }

        StringBuilder reply = new StringBuilder();
        SseEmitter emitter = new SseEmitter(180_000L);
        taskExecutor.execute(() -> {
            try {
                // Tool Calling 流式：LLM → (可选 Tool) → LLM，内容实时下发
                toolCallingService.chatStreaming(
                        request.getModel(), conversationId, request.getSystemPrompt(), userInput,
                        chunk -> {
                            reply.append(chunk);
                            try {
                                emitter.send(SseEmitter.event().data(chunk));
                            } catch (Exception e) {
                                throw new RuntimeException(e);
                            }
                        });
                emitter.send(SseEmitter.event().data("[DONE]"));
                if (withMemory) {
                    memory.addAssistantMessage(conversationId, reply.toString());
                    // 异步触发增量摘要（不阻塞本次对话）
                    summaryService.maybeTrigger(conversationId);
                }
                emitter.complete();
            } catch (Exception e) {
                log.error("LLM stream failed", e);
                emitter.completeWithError(e);
            }
        });
        return emitter;
    }
}
