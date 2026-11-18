package com.example.miniaagent.trace.domain;

import java.util.List;

/**
 * 一次执行的完整轨迹：汇总行 + 步骤列表
 * <p>
 * 查询接口的领域返回值，避免上层分别取两次再自己拼。
 */
public record TraceDetail(ExecutionTrace trace, List<ExecutionStep> steps) {
}
