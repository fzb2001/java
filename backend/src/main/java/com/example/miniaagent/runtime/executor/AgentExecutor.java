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
     * 3. 打印执行日志（上下文与提示词仅 debug 级别，提示词不输出原文）
     * 4. 结束执行
     *
     * @param agent   Agent 定义
     * @param context Agent 运行时上下文
     * @param result  执行结果（由 Runtime 传入）
     * @return 执行结果
     */
    public RuntimeResult execute(Agent agent, AgentContext context, RuntimeResult result) {
        log.info("========== 执行器开始 ==========");

        log.debug("加载上下文...");
        log.debug("用户输入: {}", context.getUserInput());
        log.debug("会话 ID: {}", context.getConversationId());
        log.debug("变量: {}", context.getVariables());
        log.debug("状态: {}", context.getState());

        log.debug("读取 Agent 定义...");
        log.info("Agent 名称: {}", agent.getName());
        log.debug("Agent 描述: {}", agent.getDescription());
        // 系统提示词属于敏感内容，仅记录长度，不输出原文
        log.debug("系统提示词长度: {}", agent.getSystemPrompt() == null ? 0 : agent.getSystemPrompt().length());

        log.info("========== 执行器结束 ==========");

        return result;
    }
}