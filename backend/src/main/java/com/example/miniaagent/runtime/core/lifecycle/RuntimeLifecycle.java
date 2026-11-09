package com.example.miniaagent.runtime.core.lifecycle;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;

/**
 * Runtime 生命周期接口
 * <p>
 * 定义 Agent 执行过程中的生命周期管理能力。
 * <p>
 * 执行流程：
 * start() → execute() → finish() / failed()
 * <p>
 * 职责：
 * - 管理执行阶段转换
 * - 在各个阶段执行钩子回调
 * - 处理异常情况
 */
public interface RuntimeLifecycle {

    /**
     * 开始执行
     * <p>
     * 在 Pipeline 执行前调用，进行初始化和准备工作。
     *
     * @param agent   Agent 定义
     * @param context Agent 运行时上下文
     * @param result  执行结果（由 Runtime 传入）
     * @return 更新后的执行结果
     */
    RuntimeResult start(Agent agent, AgentContext context, RuntimeResult result);

    /**
     * 执行 Pipeline
     * <p>
     * 调用 Pipeline 执行具体的业务逻辑。
     *
     * @param agent   Agent 定义
     * @param context Agent 运行时上下文
     * @param result  执行结果
     * @return 更新后的执行结果
     */
    RuntimeResult execute(Agent agent, AgentContext context, RuntimeResult result);

    /**
     * 完成执行
     * <p>
     * 在 Pipeline 成功执行后调用，进行清理和收尾工作。
     *
     * @param agent   Agent 定义
     * @param context Agent 运行时上下文
     * @param result  执行结果
     * @return 更新后的执行结果
     */
    RuntimeResult finish(Agent agent, AgentContext context, RuntimeResult result);

    /**
     * 执行失败
     * <p>
     * 在执行过程中发生异常时调用，进行错误处理。
     *
     * @param agent   Agent 定义
     * @param context Agent 运行时上下文
     * @param result  执行结果
     * @param e       异常信息
     * @return 更新后的执行结果
     */
    RuntimeResult failed(Agent agent, AgentContext context, RuntimeResult result, Exception e);

    /**
     * 获取当前生命周期阶段
     * <p>
     * 阶段状态保存在 AgentContext 中（AP-007），Lifecycle 本身无状态，
     * 保证单例组件在并发请求下的线程安全。
     *
     * @param context Agent 运行时上下文
     * @return 当前阶段
     */
    LifecycleStage getCurrentStage(AgentContext context);
}