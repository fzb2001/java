package com.example.miniaagent.planner.core;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.planner.model.ExecutionPlan;

/**
 * Planner 规划器接口
 * <p>
 * 定义 Agent 的任务规划能力。
 * Planner 负责将用户的输入目标分解为可执行的步骤计划。
 * <p>
 * 规划流程：
 * 1. 理解用户意图
 * 2. 分解目标为步骤
 * 3. 生成执行计划
 * 4. 返回 ExecutionPlan
 */
public interface Planner {

    /**
     * 生成执行计划
     * <p>
     * 根据 Agent 定义和运行时上下文，生成一个完整的执行计划。
     *
     * @param agent   Agent 定义
     * @param context Agent 运行时上下文
     * @return 执行计划
     */
    ExecutionPlan generatePlan(Agent agent, AgentContext context);

    /**
     * 获取规划器名称
     *
     * @return 规划器名称
     */
    String getName();
}