package com.example.miniaagent.llm.planner;

import com.example.miniaagent.llm.LlmJson;
import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.model.PlanStatus;
import com.example.miniaagent.planner.model.PlanStep;
import com.example.miniaagent.planner.model.PlanStepStatus;
import com.example.miniaagent.planner.port.ActionDescriptor;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * LLM 计划应答解析器
 * <p>
 * 负责把模型返回的文本转成领域对象，并做必要的契约校验：
 * - 容忍 ```json 代码块包裹
 * - 步骤数量 0-8；**0 表示本次不需要调用工具**（模型直接作答）
 * - steps 字段必须存在：缺失或 null 视为脏输出，不走「空计划」语义
 * - action 必须在当前可用能力列表内
 * - inputMapping 的参数名必须属于该 action 声明的输入参数
 * - inputMapping 的取值是 JsonPath（$.xxx）或标量字面量；结构型参数不接受字面量
 * <p>
 * <b>为什么校验参数名</b>：Tool 执行时按参数名取值（如 QUERY_METRIC 读 serverId），
 * 模型若臆造参数名（如"CPU使用率"），工具只会拿到 null，计划能跑通但结果是错的。
 * 这类"静默错误"比直接失败更难排查，因此在解析层直接拒绝并回退规则 Planner。
 * <p>
 * 任何不满足契约的情况都抛出异常，由 LlmPlanner 决定是否回退。
 */
@Component
@RequiredArgsConstructor
public class PlanResponseParser {

    private static final int MAX_STEPS = 8;

    /**
     * 可接收字面量的参数类型前缀（与 Tool 元数据里的类型描述对齐）
     */
    private static final List<String> SCALAR_TYPE_PREFIXES = List.of(
            "String", "int", "Integer", "long", "Long", "double", "Double",
            "float", "Float", "boolean", "Boolean", "Number");

    private final ObjectMapper objectMapper;

    /**
     * 解析并校验模型返回的计划
     *
     * @param raw     模型原始输出
     * @param actions 当前可用能力及其参数契约
     * @return 领域层的执行计划
     * @throws IllegalArgumentException 输出不符合契约
     */
    public ExecutionPlan parse(String raw, List<ActionDescriptor> actions) {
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

        // 缺字段或 null：模型没按契约回答，交给 LlmPlanner 回退规则计划（宁多查一次）
        if (draft.getSteps() == null) {
            throw new IllegalArgumentException("计划缺少 steps 字段");
        }
        // 显式 []：模型主动声明本次不需要工具，放行后由 ResponderNode 直接作答（ADR-009）
        if (draft.getSteps().size() > MAX_STEPS) {
            throw new IllegalArgumentException("计划步骤过多: " + draft.getSteps().size());
        }

        Map<String, ActionDescriptor> byAction = indexActions(actions);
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
            if (!byAction.isEmpty() && !byAction.containsKey(action)) {
                throw new IllegalArgumentException("第 " + index + " 步使用了未知 action: "
                        + action + "，可用: " + byAction.keySet());
            }

            Map<String, String> inputMapping = draftStep.getInputMapping();
            validateInputMapping(index, action, inputMapping, byAction.get(action));

            PlanStep step = new PlanStep();
            step.setStepId(StringUtils.hasText(draftStep.getStepId())
                    ? draftStep.getStepId().trim()
                    : "llm-step-" + index);
            step.setName(StringUtils.hasText(draftStep.getName()) ? draftStep.getName().trim() : action);
            step.setDescription(draftStep.getDescription());
            step.setAction(action);
            if (inputMapping != null) {
                step.setInputMapping(new HashMap<>(inputMapping));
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
     * 校验单步的 inputMapping
     * <p>
     * 三条规则：
     * 1. 参数名必须属于该 action 声明的输入参数（仅当声明了契约时校验，避免误伤）
     * 2. 取值可以是 JsonPath（以 $ 开头），引用前面步骤的 outputKey
     * 3. 取值也可以是字面量（如 server-001），但**只能用于标量参数**；
     *    Object / List 类型参数写字面量一定拿不到结构，属于"能跑但结果错"，直接拒绝
     */
    private void validateInputMapping(int index,
                                      String action,
                                      Map<String, String> inputMapping,
                                      ActionDescriptor descriptor) {
        if (inputMapping == null || inputMapping.isEmpty()) {
            return;
        }
        if (descriptor != null && descriptor.hasInputContract()) {
            Set<String> allowedParams = descriptor.inputParams().keySet();
            for (String param : inputMapping.keySet()) {
                if (!allowedParams.contains(param)) {
                    throw new IllegalArgumentException("第 " + index + " 步（" + action
                            + "）的 inputMapping 参数 \"" + param + "\" 不属于该 action，可用参数: "
                            + allowedParams);
                }
            }
        }
        for (Map.Entry<String, String> entry : inputMapping.entrySet()) {
            String value = entry.getValue();
            if (!StringUtils.hasText(value)) {
                throw new IllegalArgumentException("第 " + index + " 步（" + action + "）的参数 \""
                        + entry.getKey() + "\" 取值为空");
            }
            if (value.trim().startsWith("$")) {
                continue;
            }
            // 字面量：只有标量参数可以用，结构型参数必须引用上游结果
            String typeHint = descriptor == null ? null : descriptor.inputParams().get(entry.getKey());
            if (typeHint != null && !isScalarType(typeHint)) {
                throw new IllegalArgumentException("第 " + index + " 步（" + action + "）的参数 \""
                        + entry.getKey() + "\" 需要 " + typeHint
                        + "，必须用 \"$.<outputKey>\" 引用上游结果，不能写字面量: " + value);
            }
        }
    }

    /**
     * 依据参数说明的首个类型词判断是否标量
     * <p>
     * 说明文本由 Tool 元数据提供（如 "String，服务器ID"）。
     * 这是临时约定，后续可改为结构化的 schema（type/required/description）。
     */
    private boolean isScalarType(String typeHint) {
        String hint = typeHint.trim();
        for (String scalar : SCALAR_TYPE_PREFIXES) {
            if (hint.startsWith(scalar)) {
                return true;
            }
        }
        return false;
    }

    private Map<String, ActionDescriptor> indexActions(List<ActionDescriptor> actions) {
        Map<String, ActionDescriptor> byAction = new LinkedHashMap<>();
        if (actions == null || actions.isEmpty()) {
            return byAction;
        }
        for (ActionDescriptor action : actions) {
            if (action == null || !StringUtils.hasText(action.action())) {
                continue;
            }
            byAction.putIfAbsent(normalizeAction(action.action()), action);
        }
        return byAction;
    }

    /**
     * 从模型输出中提取 JSON 对象，容忍 markdown 代码块与前后说明文字
     *
     * @param raw 模型原始输出
     * @return JSON 文本
     */
    static String extractJson(String raw) {
        return LlmJson.extractObject(raw);
    }

    private String normalizeAction(String action) {
        return action == null ? "" : action.trim().toUpperCase(Locale.ROOT);
    }
}
