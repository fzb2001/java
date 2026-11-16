package com.example.miniaagent.runtime.api.stream;

import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 流式事件出口工厂
 * <p>
 * 控制器只依赖这个接口创建 {@link StreamSink}，好处是单测可以注入假实现直接断言事件序列，
 * 不必和 MockMvc 的异步 flush 时机较劲（SseEmitter 的早期 send 会在 initialize 时才回放）。
 */
@FunctionalInterface
public interface StreamSinkFactory {

    /**
     * @param emitter 本次连接的 SSE emitter
     * @return 事件出口
     */
    StreamSink create(SseEmitter emitter);
}
