package com.example.miniaagent.event;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 事件基础类
 * <p>
 * 所有事件的基类，定义事件的基本属性。
 * <p>
 * 符合 AP-004: EventBus 负责事件传播
 * 符合 AP-028: 状态变化必须可观察
 */
@Data
public abstract class Event {

    /**
     * 事件唯一标识
     */
    private String eventId;

    /**
     * 事件类型
     */
    private String eventType;

    /**
     * 追踪 ID
     */
    private String traceId;

    /**
     * 事件发生时间
     */
    private LocalDateTime timestamp;

    /**
     * 创建事件实例
     *
     * @param eventType 事件类型
     * @param traceId   追踪 ID
     */
    protected Event(String eventType, String traceId) {
        this.eventId = java.util.UUID.randomUUID().toString();
        this.eventType = eventType;
        this.traceId = traceId;
        this.timestamp = LocalDateTime.now();
    }
}