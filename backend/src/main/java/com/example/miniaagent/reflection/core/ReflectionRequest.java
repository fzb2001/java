package com.example.miniaagent.reflection.core;

import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.model.PlanStep;

import java.util.List;

/**
 * 反思的输入快照
 * <p>
 * 只带判断所必需的信息：目标、失败的步骤、当时的工具、错误原文、还有哪些工具可换。
 * 刻意不传 Tool 实例与 RuntimeData 全量——反思是决策，不该看到实现细节。
 *
 * @param plan                所属计划（取 goal 与已完成步骤）
 * @param step                失败的步骤
 * @param stepIndex           失败步骤下标
 * @param capabilityId        该步骤落入的能力域，可能为空（工具解析阶段就失败）
 * @param toolId              失败的工具 ID，可能为空
 * @param errorMessage        错误原文
 * @param alternativeToolIds  同一能力域下除当前工具外的其他工具 ID
 */
public record ReflectionRequest(
        ExecutionPlan plan,
        PlanStep step,
        int stepIndex,
        String capabilityId,
        String toolId,
        String errorMessage,
        List<String> alternativeToolIds) {
}
