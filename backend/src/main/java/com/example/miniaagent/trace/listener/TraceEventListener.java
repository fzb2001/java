package com.example.miniaagent.trace.listener;

import com.example.miniaagent.event.EventBus;
import com.example.miniaagent.event.ExecutionPlanCompletedEvent;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 执行摘要监听器
 * <p>
 * EventBus 的第一个生产消费者：每完成一次计划输出一行结构化摘要，
 * 便于在日志里按 traceId 快速定位一轮执行，而不是在几十行 Pipeline 日志里翻找。
 * <p>
 * 只做旁路观察，不参与执行，也不写库——落库由 {@code TraceService} 在 Runtime 收口完成，
 * 因为那里才拿得到回填后的 token / 模型统计。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TraceEventListener {

    private final EventBus eventBus;

    @PostConstruct
    public void subscribe() {
        eventBus.subscribe(ExecutionPlanCompletedEvent.class, this::onPlanCompleted);
    }

    /**
     * 计划完成时记录摘要
     *
     * @param event 计划完成事件
     */
    void onPlanCompleted(ExecutionPlanCompletedEvent event) {
        log.info("执行摘要: traceId={}, planId={}, success={}, steps={}/{} , {}ms",
                event.getTraceId(),
                event.getPlanId(),
                event.isSuccess(),
                event.getCompletedSteps(),
                event.getTotalSteps(),
                event.getDuration());
    }
}
