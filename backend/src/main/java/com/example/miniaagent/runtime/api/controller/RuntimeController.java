package com.example.miniaagent.runtime.api.controller;

import com.example.miniaagent.common.response.R;
import com.example.miniaagent.common.enums.State;
import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.agent.service.AgentService;
import com.example.miniaagent.context.ContextWindow;
import com.example.miniaagent.context.ContextWindowRequest;
import com.example.miniaagent.context.ContextWindowResult;
import com.example.miniaagent.llm.LlmClient;
import com.example.miniaagent.llm.LlmMessage;
import com.example.miniaagent.memory.ConversationMemory;
import com.example.miniaagent.memory.SummaryService;
import com.example.miniaagent.runtime.api.dto.RuntimeExecuteRequest;
import com.example.miniaagent.runtime.core.AgentRuntime;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/**
 * Runtime 控制器
 * <p>
 * 提供 Agent Runtime 的 REST API 接口，是平台核心能力的对外入口。
 * Controller 不负责业务逻辑，仅负责接收请求、调用 Runtime、返回结果。
 */
@Slf4j
@RestController
@RequestMapping("/api/runtime")
@RequiredArgsConstructor
public class RuntimeController {

    private final AgentService agentService;
    private final AgentRuntime agentRuntime;
    private final LlmClient llmClient;
    private final ConversationMemory memory;
    private final SummaryService summaryService;
    private final ContextWindow contextWindow;

    /**
     * 执行 Agent
     * <p>
     * 统一入口，不包含业务逻辑。
     * <p>
     * 直接对话模式：当 LLM 已配置（apiKey + model）时，用户输入直接发送给大模型，
     * 模型回复作为最终结果返回（systemPrompt 使用 Agent 配置的系统提示词）。
     * 未配置 LLM 时自动降级为原有的模拟工具流程，保证系统始终可用。
     *
     * @param request 执行请求
     * @return 执行结果
     */
    @PostMapping("/execute")
    public R<RuntimeResult> execute(@RequestBody RuntimeExecuteRequest request) {
        log.info("Received execute request: agentId={}, conversationId={}",
                request.getAgentId(), request.getConversationId());

        Agent agent = agentService.getById(request.getAgentId());
        if (agent == null) {
            return R.error("Agent 不存在");
        }

        AgentContext context = new AgentContext();
        context.setConversationId(request.getConversationId());
        context.setUserInput(request.getUserInput());
        context.setVariables(request.getVariables());
        context.setState(State.CREATED);
        // 填充运行时元数据（供 Planner / Trace / 权限校验使用）
        context.setAgentId(agent.getId());
        context.setUserId(request.getUserId());
        context.setTraceId(UUID.randomUUID().toString());
        context.setSource(request.getSource() != null ? request.getSource() : "API");

        RuntimeResult result;
        if (llmClient.isConfigured()) {
            // 直接对话模式：用户输入 -> 大模型 -> 回复
            result = chatWithLlm(agent, context);
        } else {
            // 降级：原有模拟工具流程
            log.warn("LLM 未配置（mini-agent.llm.api-key/model），使用模拟工具流程执行");
            result = agentRuntime.execute(agent, context);
        }

        return R.success(result);
    }

    /**
     * 直接对话模式：调用大模型，将回复写入 RuntimeResult.data。
     * <p>
     * 已接入会话记忆（ConversationMemory）：
     * addUserMessage → getMessages → 转换 LlmMessage → LLM → addAssistantMessage。
     */
    private RuntimeResult chatWithLlm(Agent agent, AgentContext context) {
        long start = System.currentTimeMillis();
        RuntimeResult result = new RuntimeResult();
        result.setAgentId(agent.getId());
        result.setConversationId(context.getConversationId());
        result.setStartTime(start);
        result.setTraceId(context.getTraceId());
        result.setModelName(llmClient.getModelName());

        String conversationId = context.getConversationId();
        String userInput = context.getUserInput();

        try {
            // 0. 构建上下文：System Prompt → Summary → 最近历史 → 当前输入
            ContextWindowResult ctx = contextWindow.build(
                    new ContextWindowRequest(conversationId, agent.getSystemPrompt(), userInput));

            // 1. 用户消息写入记忆
            memory.addUserMessage(conversationId, userInput);

            // 2. 组装 LlmMessage（按 ContextWindow 顺序）
            List<LlmMessage> llmMessages = LlmMessage.fromContext(
                    ctx.systemPrompt(), ctx.conversationSummary(), ctx.historyMessages(), ctx.currentUserInput());

            // 3. 调用 LLM（默认模型）
            log.info("Memory[{}] sending {} messages", conversationId, llmMessages.size());
            String reply = llmClient.chat(llmMessages);

            // 4. 助手回复写入记忆
            memory.addAssistantMessage(conversationId, reply);
            // 异步触发增量摘要（不阻塞本次对话）
            summaryService.maybeTrigger(conversationId);

            result.setSuccess(true);
            result.setMessage("Execution completed successfully");
            result.setData(reply);
        } catch (Exception e) {
            log.error("LLM chat failed", e);
            result.setSuccess(false);
            result.setMessage("LLM 调用失败: " + e.getMessage());
            result.setErrorMessage(e.getMessage());
        }

        long end = System.currentTimeMillis();
        result.setEndTime(end);
        result.setDuration(end - start);
        return result;
    }

    /**
     * Runtime 健康检查
     *
     * @return 健康状态
     */
    @GetMapping("/health")
    public R<String> health() {
        log.info("Runtime 健康检查");
        return R.success("ok");
    }
}