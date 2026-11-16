package com.example.miniaagent.runtime.api.stream;

import com.example.miniaagent.runtime.progress.ExecutionProgressListener;

/**
 * 流式事件出口
 * <p>
 * 故意做成一个极薄的接口，只为了两件事：
 * <ol>
 *   <li>控制器不直接依赖 {@code SseEmitter}：单测可以注入假实现断言事件名与 payload，
 *       不必和 MockMvc 的异步 flush 时机较劲</li>
 *   <li>把「写事件」与「执行进度」合成一个角色：流式场景下这两个身份天然是同一个对象</li>
 * </ol>
 * <p>
 * 继承 {@link ExecutionProgressListener} 而不是另起一套回调：控制器拿到 sink 后
 * 直接注入 {@code AgentContext}，节点通过监听器接口上报，不需要知道 SSE 的存在。
 * 实现必须保证 {@link #event} 永不抛异常：客户端断开是正常情况，不能让它冒泡到执行链。
 */
public interface StreamSink extends ExecutionProgressListener {

    /**
     * 发送一个 SSE 事件
     *
     * @param name    事件名，如 start / plan / step / answer / done / error
     * @param payload 事件体，会被序列化为 JSON；null 时发送空 data
     */
    void event(String name, Object payload);

    /**
     * @return 连接是否仍然可写
     */
    boolean isOpen();

    /**
     * @return 是否已经推送过至少一段回答内容
     */
    default boolean isAnswerStarted() {
        return false;
    }

    /**
     * @return 回答是否被中断（客户端断开、超时、token 用尽）
     */
    default boolean isAnswerTruncated() {
        return false;
    }

    /**
     * 关闭连接（幂等）
     */
    void complete();
}
