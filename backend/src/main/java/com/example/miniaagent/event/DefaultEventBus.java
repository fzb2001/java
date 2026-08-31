package com.example.miniaagent.event;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * 事件总线默认实现
 * <p>
 * 使用 ConcurrentHashMap 和 CopyOnWriteArrayList 保证线程安全。
 */
@Slf4j
@Component
public class DefaultEventBus implements EventBus {

    private final Map<Class<? extends Event>, CopyOnWriteArrayList<Consumer<? extends Event>>> handlers =
            new ConcurrentHashMap<>();

    @Override
    @SuppressWarnings("unchecked")
    public void publish(Event event) {
        log.debug("Publishing event: {} [{}]", event.getEventType(), event.getEventId());
        CopyOnWriteArrayList<Consumer<? extends Event>> eventHandlers = handlers.get(event.getClass());
        if (eventHandlers != null) {
            for (Consumer<? extends Event> handler : eventHandlers) {
                try {
                    ((Consumer<Event>) handler).accept(event);
                } catch (Exception e) {
                    log.error("Error processing event: {}", event.getEventType(), e);
                }
            }
        }
    }

    @Override
    public <T extends Event> void subscribe(Class<T> eventType, Consumer<T> handler) {
        log.info("Subscribing to event type: {}", eventType.getSimpleName());
        handlers.computeIfAbsent(eventType, k -> new CopyOnWriteArrayList<>()).add(handler);
    }

    @Override
    public <T extends Event> void unsubscribe(Class<T> eventType, Consumer<T> handler) {
        log.info("Unsubscribing from event type: {}", eventType.getSimpleName());
        CopyOnWriteArrayList<Consumer<? extends Event>> eventHandlers = handlers.get(eventType);
        if (eventHandlers != null) {
            eventHandlers.remove(handler);
        }
    }
}