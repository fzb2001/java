package com.example.miniaagent.llm;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.agent.domain.ConversationTurn;
import com.example.miniaagent.llm.planner.LlmPlanner;
import com.example.miniaagent.llm.planner.PlanResponseParser;
import com.example.miniaagent.planner.core.DefaultPlanner;
import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.model.PlanStep;
import com.example.miniaagent.planner.port.ActionCatalog;
import com.example.miniaagent.tool.DefaultToolRegistry;
import com.example.miniaagent.tool.ToolActionCatalog;
import com.example.miniaagent.tool.config.ToolRegistryConfig;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 真机判定矩阵：量化「模型会不会自己判断该不该调工具」
 * <p>
 * 只在本机有可用模型时运行，CI 不设 {@code LLM_MATRIX} 即整类跳过：
 * <pre>
 * LLM_MATRIX=true LLM_BASE_URL=http://localhost:11434/v1 LLM_API_KEY=ollama \
 *   LLM_MODEL=qwen2.5-coder:1.5b mvn -q test -Dtest=LlmJudgmentMatrixTest
 * </pre>
 * <p>
 * 每句跑 {@value #ROUNDS} 次，统计三个量：
 * <ul>
 *   <li><b>exact</b>：步数与 action 集合都符合预期</li>
 *   <li><b>directionSafe</b>：没有出现「该查却判成空计划」——这是唯一会产出假答案的方向，
 *       反方向（多查一步）只是慢</li>
 *   <li><b>consistency</b>：同一句多次判定完全一致。规划温度固定为 0，理论上应当稳定，
 *       不稳定说明端点忽略了 temperature，或模型对这套契约没有稳定表征</li>
 * </ul>
 * 换端点后要重跑本矩阵：这套提示词是针对某一类模型调过的，不是模型无关的。
 */
@EnabledIfEnvironmentVariable(named = "LLM_MATRIX", matches = "true")
class LlmJudgmentMatrixTest {

    private static final int ROUNDS = 3;
    private static final int TOTAL_CASES = 11;

    /**
     * 判定用例：expectedMinSteps == 0 表示期望空计划
     */
    private record Case(String input, int minSteps, int maxSteps, Set<String> requiredActions, String note) {
    }

    private static final List<Case> CASES = List.of(
            new Case("你好", 0, 0, Set.of(), "寒暄"),
            new Case("你能做什么？", 0, 0, Set.of(), "能力询问"),
            new Case("什么是 CPU 负载？", 0, 0, Set.of(), "概念解释"),
            new Case("为什么内存占用会越来越高？", 0, 0, Set.of(), "一般规律"),
            new Case("帮我写个查看磁盘使用率的 shell 命令", 0, 0, Set.of(), "写命令"),
            new Case("谢谢，刚才那个结论我明白了", 0, 0, Set.of(), "确认上一条"),
            new Case("查一下 server-002 现在的负载", 1, 2, Set.of("QUERY_METRIC_DEEP"), "要负载→全量版"),
            new Case("看看 server-003 的内存", 1, 2, Set.of("QUERY_METRIC"), "只要内存→基础版"),
            new Case("server-001 是不是有问题，帮我分析一下", 2, 3, Set.of("QUERY_METRIC", "ANALYZE_METRIC"), "要原因"),
            new Case("全面体检 server-001 并出一份报告", 3, 4,
                    Set.of("QUERY_METRIC_DEEP", "ANALYZE_METRIC", "GENERATE_REPORT"), "要报告"),
            new Case("那它的磁盘呢", 1, 2, Set.of("QUERY_METRIC"), "追问，历史已定 server-003"));

    @Test
    void matrix_reportsJudgmentQuality() {
        LlmProperties properties = liveProperties();
        LlmPlanner planner = new LlmPlanner(
                buildClient(properties), properties, new PlanResponseParser(new ObjectMapper()),
                realCatalog(), new DefaultPlanner());

        int exact = 0;
        int directionSafe = 0;
        int consistent = 0;
        List<String> unsafeCases = new ArrayList<>();
        List<String> unstableCases = new ArrayList<>();

        System.out.println("===== 判定矩阵（每句 " + ROUNDS + " 次）=====");

        for (Case testCase : CASES) {
            List<Plan> results = new ArrayList<>();
            for (int round = 0; round < ROUNDS; round++) {
                results.add(runOnce(planner, testCase.input()));
            }

            boolean allMatch = results.stream().allMatch(r -> matches(testCase, r));
            if (allMatch) {
                exact++;
            }

            // 安全方向：期望要工具时，任何一次判成空计划都算不安全
            boolean safe = testCase.minSteps() == 0
                    || results.stream().noneMatch(r -> r.stepCount() == 0);
            if (safe) {
                directionSafe++;
            } else {
                unsafeCases.add(testCase.input());
            }

            boolean stable = results.stream().map(Plan::signature).distinct().count() == 1;
            if (stable) {
                consistent++;
            } else {
                unstableCases.add(testCase.input());
            }

            System.out.printf("%-2s %-30s 期望 %d-%d 步 实际 %s  %s%n",
                    allMatch ? "OK" : "DIFF",
                    testCase.input(),
                    testCase.minSteps(), testCase.maxSteps(),
                    results.stream().map(r -> r.stepCount() + "步[" + String.join(",", r.actions()) + "]")
                            .collect(Collectors.joining(" | ")),
                    stable ? "" : "← 不稳定");
        }

        System.out.printf("%n===== exact %d/%d, directionSafe %d/%d, consistency %d/%d =====%n",
                exact, TOTAL_CASES, directionSafe, TOTAL_CASES, consistent, TOTAL_CASES);
        if (!unsafeCases.isEmpty()) {
            System.out.println("判空但不该判空: " + unsafeCases);
        }
        if (!unstableCases.isEmpty()) {
            System.out.println("判定不稳定: " + unstableCases);
        }

        // 只有方向不安全才算失败：多查一步只是慢，漏查会让作答在无数据时硬编
        assertTrue(directionSafe >= TOTAL_CASES - 2,
                "出现「该查却判成空计划」，会直接产出没有依据的答案: " + unsafeCases);
        assertTrue(consistent >= TOTAL_CASES - 3,
                "规划温度为 0 时判定仍在抖动，说明模型对这套契约没有稳定表征，应考虑换端点: "
                        + unstableCases);
    }

    private Plan runOnce(LlmPlanner planner, String input) {
        AgentContext context = new AgentContext();
        context.setConversationId("conv-matrix");
        context.setTraceId("trace-matrix");
        context.setUserInput(input);
        if (input.startsWith("那它的")) {
            // 追问用例：历史里已经确定过服务器，考察是否沿用而不是重新问
            context.setConversationHistory(List.of(
                    new ConversationTurn("user", "检查 server-003 的内存"),
                    new ConversationTurn("assistant", "server-003 内存 88%，超过 85% 阈值")));
        }
        ExecutionPlan plan = planner.generatePlan(agent(), context);
        return new Plan(plan.getStepCount(),
                plan.getSteps().stream().map(PlanStep::getAction).collect(Collectors.toList()));
    }

    private boolean matches(Case testCase, Plan plan) {
        if (plan.stepCount() < testCase.minSteps() || plan.stepCount() > testCase.maxSteps()) {
            return false;
        }
        return plan.actions().containsAll(testCase.requiredActions());
    }

    private record Plan(int stepCount, List<String> actions) {
        String signature() {
            return stepCount + ":" + String.join(",", actions);
        }
    }

    private static ActionCatalog realCatalog() {
        DefaultToolRegistry registry = new DefaultToolRegistry();
        new ToolRegistryConfig(registry).registerDefaultCapabilities();
        return new ToolActionCatalog(registry);
    }

    private LlmClient buildClient(LlmProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(properties.getTimeoutMs());
        factory.setReadTimeout(properties.getTimeoutMs());
        RestClient restClient = RestClient.builder()
                .baseUrl(properties.getBaseUrl())
                .requestFactory(factory)
                .build();
        return new OpenAiCompatibleClient(restClient, properties, new ObjectMapper());
    }

    private LlmProperties liveProperties() {
        LlmProperties properties = new LlmProperties();
        properties.setEnabled(true);
        properties.setBaseUrl(env("LLM_BASE_URL", "http://localhost:11434/v1"));
        properties.setApiKey(env("LLM_API_KEY", "ollama"));
        properties.setModel(env("LLM_MODEL", "qwen2.5-coder:1.5b"));
        properties.setPlanTemperature(0.0D);
        properties.setAllowFallback(false);
        properties.setThinkingEnabled(false);
        properties.setTimeoutMs(120000);
        return properties;
    }

    private String env(String key, String defaultValue) {
        String value = System.getenv(key);
        return StringUtils.hasText(value) ? value : defaultValue;
    }

    private Agent agent() {
        Agent agent = new Agent();
        agent.setId(2L);
        agent.setName("服务器监控Agent");
        agent.setDescription("分析服务器指标");
        return agent;
    }
}
