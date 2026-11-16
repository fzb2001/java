package com.example.miniaagent.common.concurrent;

import org.slf4j.MDC;
import org.springframework.core.task.TaskDecorator;

import java.util.Map;

/**
 * 把调用线程的 MDC 传递到线程池线程
 * <p>
 * 流式执行跑在 {@code agent-stream-*} 线程上，如果不做传递，日志里的 traceId 会全部丢失，
 * 排查「这次请求到底跑了什么」就得靠时间戳猜。
 * <p>
 * 注意必须在任务结束后恢复原有 MDC：线程是复用的，残留上下文会串到下一个任务上。
 */
public class MdcTaskDecorator implements TaskDecorator {

    @Override
    public Runnable decorate(Runnable runnable) {
        Map<String, String> captured = MDC.getCopyOfContextMap();
        return () -> {
            Map<String, String> previous = MDC.getCopyOfContextMap();
            try {
                if (captured != null) {
                    MDC.setContextMap(captured);
                } else {
                    MDC.clear();
                }
                runnable.run();
            } finally {
                if (previous != null) {
                    MDC.setContextMap(previous);
                } else {
                    MDC.clear();
                }
            }
        };
    }
}
