package com.example.miniaagent.runtime.api.stream;

/**
 * 流式事件出口
 * <p>
 * 故意做成一个极薄的接口，只为了两件事：
 * <ol>
 *   <li>控制器不直接依赖 {@code SseEmitter}，单测可以注入假实现断言事件名与 payload，
 *       不必写脆弱的 MockMvc 异步断言</li>
 *   <li>把「写事件」与「进度语义」解耦：{@code SseStreamSink} 同时实现
 *       {@link com.example.miniaagent.runtime.progress.ExecutionProgressListener}</li>
 * </ol>
 * 实现必须保证 {@link #event} 永不抛异常：客户端断开是正常情况，不能让它冒泡到执行链。
 */
public interface StreamSink {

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
     * 关闭连接（幂等）
     */
    void complete();
}
