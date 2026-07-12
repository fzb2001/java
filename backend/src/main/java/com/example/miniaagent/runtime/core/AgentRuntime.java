package com.example.miniaagent.runtime.core;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;

/**
 * Agent Runtime 接口
 * <p>
 * 定义 Agent 运行时的核心能力，负责管理 Agent 的执行生命周期。
 * Runtime 是整个 Agent 系统的核心调度器，不负责具体业务逻辑。
 */
public interface AgentRuntime {

    /**
     * 执行 Agent
     * <p>
     * 负责组织整个执行流程：
     * 1. 创建执行上下文
     * 2. 调用 Pipeline 执行
     * 3. 管理执行生命周期
     * 4. 返回执行结果
     *
     * @param agent   Agent 定义
     * @param context Agent 运行时上下文
     * @return 执行结果
     */
    RuntimeResult execute(Agent agent, AgentContext context);
}