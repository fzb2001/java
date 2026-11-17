package com.example.miniaagent.planner.core;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.planner.model.ExecutionPlan;

/**
 * Planner 规划器接口
 * <p>
 * 定义 Agent 的任务规划能力：把用户输入分解为可执行的步骤计划。
 * <p>
 * <b>唯一实现是 LlmPlanner</b>（ADR-010）。规则 Planner 已移除：
 * 它写死「查询→分析→报告」三步且零分支，在模型调用失败时会把
 * 「理解用户意图」静默降级成「永远走同一条流水线」，
 * 对「你好」这类请求也会跑去查指标。宁可明确报错，也不要这种假成功。
 * <p>
 * {@link #getName()} 是 default 方法，因此本接口是函数式接口，
 * 测试里可以直接写 {@code (agent, context) -> plan} 造一个固定计划。
 */
public interface Planner {

    /**
     * 生成执行计划
     * <p>
     * 返回的步骤数可以为 0——表示「本次不需要调用工具」，由作答节点直接用模型知识回答。
     *
     * @param agent   Agent 定义
     * @param context Agent 运行时上下文
     * @return 执行计划（步骤数 0-8）
     */
    ExecutionPlan generatePlan(Agent agent, AgentContext context);

    /**
     * 获取规划器名称，仅用于日志与排查
     *
     * @return 规划器名称
     */
    default String getName() {
        return "Planner";
    }
}
