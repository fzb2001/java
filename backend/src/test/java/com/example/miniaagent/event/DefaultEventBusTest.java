package com.example.miniaagent.event;

import com.example.miniaagent.planner.model.PlanStep;
import com.example.miniaagent.planner.model.PlanStepStatus;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * DefaultEventBus 单元测试
 * <p>
 * 覆盖：发布 / 订阅 / 取消订阅、单个订阅者异常隔离。
 */
class DefaultEventBusTest {

    private final DefaultEventBus eventBus = new DefaultEventBus();

    private PlanStepStartedEvent startedEvent(String planId, String stepId) {
        PlanStep step = new PlanStep();
        step.setStepId(stepId);
        step.setName("步骤-" + stepId);
        return new PlanStepStartedEvent(planId, step, "trace-1");
    }

    @Test
    void publish_notifiesSubscribers() {
        List<Event> received = new ArrayList<>();
        eventBus.subscribe(PlanStepStartedEvent.class, received::add);

        PlanStepStartedEvent event = startedEvent("plan-1", "s1");

        eventBus.publish(event);

        assertEquals(1, received.size());
        assertEquals(event, received.get(0));
    }

    @Test
    void publish_onlyNotifiesMatchingType() {
        List<Event> started = new ArrayList<>();
        List<Event> completed = new ArrayList<>();
        eventBus.subscribe(PlanStepStartedEvent.class, started::add);
        eventBus.subscribe(PlanStepCompletedEvent.class, completed::add);

        eventBus.publish(startedEvent("plan-1", "s1"));

        assertEquals(1, started.size());
        assertTrue(completed.isEmpty());
    }

    @Test
    void unsubscribe_removesHandler() {
        AtomicInteger count = new AtomicInteger();
        Consumer<PlanStepStartedEvent> handler = e -> count.incrementAndGet();

        eventBus.subscribe(PlanStepStartedEvent.class, handler);
        eventBus.publish(startedEvent("plan-1", "s1"));
        assertEquals(1, count.get());

        eventBus.unsubscribe(PlanStepStartedEvent.class, handler);
        eventBus.publish(startedEvent("plan-2", "s2"));
        assertEquals(1, count.get());
    }

    @Test
    void subscriberException_doesNotBlockOthers() {
        List<Event> received = new ArrayList<>();
        eventBus.subscribe(PlanStepStartedEvent.class, e -> {
            throw new RuntimeException("subscriber failed");
        });
        eventBus.subscribe(PlanStepStartedEvent.class, received::add);

        eventBus.publish(startedEvent("plan-1", "s1"));

        // 抛异常的订阅者不影响其他订阅者
        assertEquals(1, received.size());
    }
}
