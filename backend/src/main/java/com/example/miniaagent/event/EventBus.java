package com.example.miniaagent.event;

import java.util.function.Consumer;

/**
 * 事件总线接口
 * <p>
 * 负责模块之间事件通信，发布事件和订阅事件。
 * EventBus 负责通知，不负责业务处理。
 * <p>
 * 符合 AP-004: EventBus 负责事件传播
 */
public interface EventBus {

    /**
     * 发布事件
     *
     * @param event 要发布的事件
     */
    void publish(Event event);

    /**
     * 订阅指定类型的事件
     *
     * @param eventType 事件类型
     * @param handler   事件处理器
     */
    <T extends Event> void subscribe(Class<T> eventType, Consumer<T> handler);

    /**
     * 取消订阅
     *
     * @param eventType 事件类型
     * @param handler   事件处理器
     */
    <T extends Event> void unsubscribe(Class<T> eventType, Consumer<T> handler);
}