package com.example.miniaagent.llm.planner;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.llm.LlmClient;
import com.example.miniaagent.llm.LlmException;
import com.example.miniaagent.llm.LlmMessage;
import com.example.miniaagent.llm.LlmProperties;
import com.example.miniaagent.llm.LlmRequest;
import com.example.miniaagent.llm.LlmResponse;
import com.example.miniaagent.planner.core.Planner;
import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.port.ActionCatalog;
import com.example.miniaagent.planner.port.ActionDescriptor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 基于 LLM 的规划器
 * <p>
 * 设计要点：
 * - 默认 {@link Primary}，但未启用 / 未配置 / 调用失败时自动回退 {@link com.example.miniaagent.planner.core.DefaultPlanner}
 * - 只让模型输出 action 标识，不暴露 Tool 实例（ADR-004）
 * - 输出必须通过 {@link PlanResponseParser} 的契约校验，避免"看起来能跑"的脏计划
 * - 失败绝不阻断执行：保证 Demo 与 CI 在无网络、无 Key 时仍可用
 */
@Slf4j
@Component
@Primary
public class LlmPlanner implements Planner {

    private final LlmClient llmClient;
    private final LlmProperties properties;
    private final PlanResponseParser responseParser;
    private final ActionCatalog actionCatalog;
    private final Planner fallbackPlanner;

    public LlmPlanner(LlmClient llmClient,
                      LlmProperties properties,
                      PlanResponseParser responseParser,
                      ActionCatalog actionCatalog,
                      @Qualifier("defaultPlanner") Planner fallbackPlanner) {
        this.llmClient = llmClient;
        this.properties = properties;
        this.responseParser = responseParser;
        this.actionCatalog = actionCatalog;
        this.fallbackPlanner = fallbackPlanner;
    }

    @Override
    public ExecutionPlan generatePlan(Agent agent, AgentContext context) {
        if (!isAvailable()) {
            if (!properties.isAllowFallback()) {
                throw new LlmException("LLM 未启用或未配置 base-url");
            }
            log.debug("LLM 未启用，使用规则 Planner");
            return fallbackPlanner.generatePlan(agent, context);
        }

        List<ActionDescriptor> actions = actionCatalog.listActions();
        if (actions.isEmpty()) {
            return fallback(agent, context, "没有可用的 action");
        }

        long start = System.currentTimeMillis();
        try {
            LlmResponse response = llmClient.chat(LlmRequest.builder()
                    .model(properties.getModel())
                    .messages(List.of(
                            LlmMessage.system(buildSystemPrompt(actions)),
                            LlmMessage.user(buildUserPrompt(agent, context))))
                    .temperature(properties.getTemperature())
                    .maxTokens(properties.getMaxTokens())
                    .jsonMode(properties.isJsonMode())
                    .build());

            Set<String> allowedActions = actions.stream()
                    .map(ActionDescriptor::action)
                    .collect(Collectors.toSet());
            ExecutionPlan plan = responseParser.parse(response.getContent(), allowedActions);

            Integer tokens = response.getUsage() != null ? response.getUsage().getTotalTokens() : null;
            log.info("LLM 规划完成: model={}, steps={}, tokens={}, 耗时={}ms",
                    response.getModel(), plan.getStepCount(), tokens, System.currentTimeMillis() - start);
            return plan;
        } catch (Exception e) {
            if (!properties.isAllowFallback()) {
                if (e instanceof LlmException llmException) {
                    throw llmException;
                }
                throw new LlmException("LLM 规划失败: " + e.getMessage(), e);
            }
            return fallback(agent, context, e.getMessage());
        }
    }

    @Override
    public String getName() {
        return "LlmPlanner";
    }

    private boolean isAvailable() {
        return properties.isEnabled() && StringUtils.hasText(properties.getBaseUrl());
    }

    private ExecutionPlan fallback(Agent agent, AgentContext context, String reason) {
        log.warn("LLM 规划不可用，回退规则 Planner: {}", reason);
        return fallbackPlanner.generatePlan(agent, context);
    }

    private String buildSystemPrompt(List<ActionDescriptor> actions) {
        StringBuilder prompt = new StringBuilder(512);
        prompt.append("你是任务规划器。根据用户请求和可用能力生成执行计划。\n")
                .append("只输出 JSON，不要 markdown 代码块，不要任何解释。\n\n")
                .append("JSON 结构：\n")
                .append("{\"name\":\"计划名称\",\"goal\":\"目标\",\"steps\":[")
                .append("{\"name\":\"步骤名\",\"description\":\"这一步做什么\",")
                .append("\"action\":\"ACTION\",\"inputMapping\":{\"参数名\":\"$.上游outputKey\"},")
                .append("\"outputKey\":\"结果键\"}]}\n\n")
                .append("规则：\n")
                .append("1. action 只能取下列值：\n");
        for (ActionDescriptor action : actions) {
            prompt.append("- ").append(action.action()).append(": ")
                    .append(StringUtils.hasText(action.description()) ? action.description() : "无描述")
                    .append('\n');
        }
        prompt.append("2. 步骤数量 1-8 个，按执行顺序排列\n")
                .append("3. 后续步骤需要使用前一步结果时，inputMapping 的值写 \"$.<outputKey>\"\n")
                .append("4. 第一步通常不需要 inputMapping\n")
                .append("5. outputKey 使用英文小驼峰，且不要重复\n");
        return prompt.toString();
    }

    private String buildUserPrompt(Agent agent, AgentContext context) {
        StringBuilder prompt = new StringBuilder(256);
        prompt.append("Agent 名称: ").append(safe(agent.getName())).append('\n')
                .append("Agent 描述: ").append(safe(agent.getDescription())).append('\n')
                .append("系统提示词: ").append(safe(agent.getSystemPrompt())).append('\n')
                .append("用户请求: ").append(safe(context.getUserInput())).append('\n');
        if (context.getVariables() != null && !context.getVariables().isEmpty()) {
            prompt.append("额外变量: ").append(context.getVariables()).append('\n');
        }
        return prompt.toString();
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }
}
