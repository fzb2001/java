package com.example.miniaagent.runtime.executor;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Agent 执行器
 * <p>
 * executor 目录是执行器家族，负责各类执行任务：
 * - AgentExecutor：执行 Agent
 * - NodeExecutor（预留）：执行 Pipeline Node
 * - PipelineExecutor（预留）：执行整个 Pipeline
 * - WorkflowExecutor（预留）：执行工作流
 * - GraphExecutor（预留）：执行图结构
 * <p>
 * 当前负责真正执行一次 Agent，不负责生命周期管理，只负责具体执行逻辑。
 */
@Slf4j
@Component
public class AgentExecutor {

    /**
     * 执行 Agent
     * <p>
     * 第一版执行流程：
     * 1. 开始执行
     * 2. 读取 Context
     * 3. 打印执行日志
     * 4. 结束执行
     *
     * @param agent   Agent 定义
     * @param context Agent 运行时上下文
     * @param result  执行结果（由 Runtime 传入）
     * @return 执行结果
     */
    public RuntimeResult execute(Agent agent, AgentContext context, RuntimeResult result) {
        log.info("========== Executor Started ==========");

        log.info("Loading Context...");
        log.info("UserInput: {}", context.getUserInput());
        log.info("ConversationId: {}", context.getConversationId());
        log.info("Variables: {}", context.getVariables());
        log.info("State: {}", context.getState());
        log.info("Context Loaded");

        log.info("Reading Agent Definition...");
        log.info("Agent Name: {}", agent.getName());
        log.info("Agent Description: {}", agent.getDescription());
        log.info("System Prompt: {}", agent.getSystemPrompt());

        log.info("Executing Agent logic...");

        log.info("========== Executor Finished ==========");

        return result;
    }
}