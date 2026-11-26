package com.example.miniaagent.reflection.core;

/**
 * 反思结论：失败之后怎么走
 */
public enum ReflectionAction {

    /**
     * 同一工具再试一次（通常是超时、连接抖动、限流等瞬时错误）
     */
    RETRY,

    /**
     * 换一个工具重新执行（当前能力域下存在其他实现）
     */
    SWITCH_TOOL,

    /**
     * 放弃并快速失败（输入非法、权限不足、工具不存在等确定性错误）
     */
    ABORT
}
