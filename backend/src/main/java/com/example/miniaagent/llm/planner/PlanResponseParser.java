package com.example.miniaagent.llm.planner;

import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.model.PlanStatus;
import com.example.miniaagent.planner.model.PlanStep;
import com.example.miniaagent.planner.model.PlanStepStatus;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * LLM 计划应答解析器
 * <p>
 * 负责把模型返回的文本转成领域对象，并做必要的契约校验：
 * - 容忍 ```json 代码块包裹
 * - 步骤数量 1-8
 * - action 必须在当前可用能力列表内
 * 任何不满足契约的情况都抛出异常，由 LlmPlanner 决定是否回退。
 */
@Component
@RequiredArgsConstructor
public class PlanResponseParser {

    private static final int MIN_STEPS = 1;
    private static final int MAX_STEPS = 8;

    private final ObjectMapper objectMapper;

    /**
     * 解析并校验模型返回的计划
     *
     * @param raw            模型原始输出
     * @param allowedActions 当前可用的 action 集合
     * @return 领域层的执行计划
     * @throws IllegalArgumentException 输出不符合契约
     */
    public ExecutionPlan parse(String raw, Set<String> allowedActions) {
        if (!StringUtils.hasText(raw)) {
            throw new IllegalArgumentException("LLM 返回内容为空");
        }

        LlmPlanDraft draft;
        try {
            draft = objectMapper.readValue(extractJson(raw), LlmPlanDraft.class);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("计划 JSON 解析失败: " + e.getMessage(), e);
        }

        if (draft.getSteps() == null || draft.getSteps().size() < MIN_STEPS) {
            throw new IllegalArgumentException("计划没有 steps");
        }
        if (draft.getSteps().size() > MAX_STEPS) {
            throw new IllegalArgumentException("计划步骤过多: " + draft.getSteps().size());
        }

        Set<String> allowed = normalize(allowedActions);
        LocalDateTime now = LocalDateTime.now();

        ExecutionPlan plan = new ExecutionPlan();
        plan.setPlanId(UUID.randomUUID().toString());
        plan.setName(StringUtils.hasText(draft.getName()) ? draft.getName().trim() : "LLM 执行计划");
        plan.setGoal(StringUtils.hasText(draft.getGoal()) ? draft.getGoal().trim() : "");
        plan.setStatus(PlanStatus.CREATED);
        plan.setCurrentStep(0);
        plan.setCreateTime(now);
        plan.setUpdateTime(now);

        int index = 1;
        for (LlmPlanDraft.Step draftStep : draft.getSteps()) {
            if (draftStep == null) {
                throw new IllegalArgumentException("存在空步骤");
            }
            String action = normalizeAction(draftStep.getAction());
            if (!StringUtils.hasText(action)) {
                throw new IllegalArgumentException("第 " + index + " 步缺少 action");
            }
            if (!allowed.isEmpty() && !allowed.contains(action)) {
                throw new IllegalArgumentException("第 " + index + " 步使用了未知 action: "
                        + action + "，可用: " + allowed);
            }

            PlanStep step = new PlanStep();
            step.setStepId(StringUtils.hasText(draftStep.getStepId())
                    ? draftStep.getStepId().trim()
                    : "llm-step-" + index);
            step.setName(StringUtils.hasText(draftStep.getName()) ? draftStep.getName().trim() : action);
            step.setDescription(draftStep.getDescription());
            step.setAction(action);
            if (draftStep.getInputMapping() != null) {
                step.setInputMapping(new HashMap<>(draftStep.getInputMapping()));
            }
            step.setOutputKey(StringUtils.hasText(draftStep.getOutputKey())
                    ? draftStep.getOutputKey().trim()
                    : null);
            step.setStatus(PlanStepStatus.PENDING);

            plan.addStep(step);
            index++;
        }

        return plan;
    }

    /**
     * 从模型输出中提取 JSON 对象，容忍 markdown 代码块与前后说明文字
     *
     * @param raw 模型原始输出
     * @return JSON 文本
     */
    static String extractJson(String raw) {
        String text = raw.trim();
        if (text.startsWith("```")) {
            int firstNewline = text.indexOf('\n');
            if (firstNewline > 0) {
                text = text.substring(firstNewline + 1);
            }
            int fence = text.lastIndexOf("```");
            if (fence >= 0) {
                text = text.substring(0, fence);
            }
            text = text.trim();
        }

        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start < 0 || end <= start) {
            throw new IllegalArgumentException("未找到 JSON 对象");
        }
        return text.substring(start, end + 1);
    }

    private Set<String> normalize(Set<String> actions) {
        if (actions == null || actions.isEmpty()) {
            return Set.of();
        }
        return actions.stream()
                .filter(StringUtils::hasText)
                .map(action -> action.trim().toUpperCase(Locale.ROOT))
                .collect(Collectors.toSet());
    }

    private String normalizeAction(String action) {
        return action == null ? "" : action.trim().toUpperCase(Locale.ROOT);
    }
}
