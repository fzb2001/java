package com.example.miniaagent.runtime.progress;

import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.model.PlanStep;

/**
 * 执行进度监听器
 * <p>
 * 一次执行过程中的「旁路观察者」：只向外播报进度，不参与决策、不改变结果。
 * 由传输层（SSE 控制器）挂到 {@link com.example.miniaagent.agent.domain.AgentContext} 上，
 * 同步接口与单测不设置时使用 {@link #NOOP}，行为与接入前完全一致。
 * <p>
 * 为什么挂在 AgentContext 而不是 ThreadLocal / EventBus：
 * <ul>
 *   <li>ThreadLocal 在线程池复用下必须 finally 清理，漏清理会把上一个请求的 sink 泄漏给下一个请求</li>
 *   <li>EventBus 需要「订阅 → 执行 → 反订阅」，忘记反订阅会把 emitter 永久挂在全局订阅表里；且
 *       作答增量每秒几十条，属于 token 管道而非领域事件，不适合走事件总线</li>
 *   <li>AgentContext 的生命周期与单次请求严格一致，天然线程隔离，不需要清理（AP-007：AgentContext 是运行状态空间）</li>
 * </ul>
 * <p>
 * 实现约定：所有方法都不得抛异常。调用方（Pipeline / 节点）会做一次兜底 try-catch，
 * 但监听器自己更应该吞掉「客户端已断开」这类正常情况。
 */
public interface ExecutionProgressListener {

    /**
     * 空实现：同步接口、单测、以及未开启流式时使用
     */
    ExecutionProgressListener NOOP = new ExecutionProgressListener() {
    };

    /**
     * 是否希望作答走流式输出
     * <p>
     * 调用方据此在 {@code llmClient.chat()} 与 {@code llmClient.streamChat()} 之间选择，
     * 而不是用 instanceof 判断具体实现——这样 ResponderNode 不依赖传输层类型。
     *
     * @return true 表示希望边生成边推送；默认 false（保持同步行为）
     */
    default boolean streamsAnswer() {
        return false;
    }

    /**
     * 计划生成完成
     *
     * @param plan 执行计划（此时各步尚未执行）
     */
    default void onPlanReady(ExecutionPlan plan) {
    }

    /**
     * 某一步开始执行
     *
     * @param step  当前步骤
     * @param index 步骤下标（从 0 开始）
     * @param total 步骤总数
     */
    default void onStepStarted(PlanStep step, int index, int total) {
    }

    /**
     * 某一步执行结束
     *
     * @param step       当前步骤
     * @param success    是否成功
     * @param durationMs 耗时（毫秒）
     */
    default void onStepFinished(PlanStep step, boolean success, long durationMs) {
    }

    /**
     * 作答增量
     *
     * @param delta 本次新增的文本片段
     */
    default void onAnswerDelta(String delta) {
    }

    /**
     * 作答结束
     *
     * @param fullText  完整文本
     * @param truncated 是否被中断（客户端断开、超时等导致只输出了部分内容）
     */
    default void onAnswerFinished(String fullText, boolean truncated) {
    }

    /**
     * 客户端是否已断开
     * <p>
     * 流式实现返回真实标志，用来让读取循环尽快停止，避免为一个已经关掉的页面继续烧 token。
     *
     * @return true 表示应停止推送
     */
    default boolean isCancelled() {
        return false;
    }
}
