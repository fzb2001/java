package com.example.miniaagent.common.enums;

/**
 * Agent 执行状态枚举
 * <p>
 * 定义 Agent 在生命周期中的各种执行状态。
 */
public enum State {

    /**
     * 已创建，尚未开始执行
     */
    CREATED,

    /**
     * 运行中
     */
    RUNNING,

    /**
     * 执行完成，成功结束
     */
    FINISHED,

    /**
     * 执行失败
     */
    FAILED
}