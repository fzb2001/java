package com.example.miniaagent.orchestration.service.impl;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.agent.service.AgentService;
import com.example.miniaagent.auth.UserContext;
import com.example.miniaagent.auth.UserPrincipal;
import com.example.miniaagent.common.enums.State;
import com.example.miniaagent.common.exception.BusinessException;
import com.example.miniaagent.orchestration.domain.ChainResult;
import com.example.miniaagent.orchestration.domain.ChainStage;
import com.example.miniaagent.orchestration.service.AgentChainService;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import com.example.miniaagent.runtime.core.AgentRuntime;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Agent 串行协作实现
 * <p>
 * 每个阶段都调用同一个 {@link AgentRuntime#execute}，只是各自新建一份 {@link AgentContext}——
 * 这样「上下文隔离」不是靠约定，而是结构上就不可能共享：两个 Context 是不同的对象，
 * 阶段之间只通过<b>上一阶段的输出文本</b>传递信息。
 * <p>
 * 链上每个 Agent 各自落一条 trace，靠 {@code chainId} 串起来；
 * 单 Agent 执行的 trace 没有 chainId，两者互不干扰。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AgentChainServiceImpl implements AgentChainService {

    /**
     * 串行协作的最少 Agent 数
     */
    private static final int MIN_AGENTS = 2;

    /**
     * 阶段上限：PRD 明确不做 DAG，链过长只会把延迟叠起来
     */
    private static final int MAX_STAGES = 5;

    private final AgentService agentService;
    private final AgentRuntime agentRuntime;
    private final ObjectMapper objectMapper;

    @Override
    public ChainResult run(List<Long> agentIds, String conversationId, String userInput, String userId) {
        if (!StringUtils.hasText(userInput)) {
            throw new BusinessException(400, "userInput 不能为空");
        }

        List<Agent> agents = resolveAgents(agentIds);
        String chainId = UUID.randomUUID().toString();
        // 未指定会话时用 chainId 兜底：轨迹仍可按 conversationId 查到，且不会串到别人的会话里
        String sessionId = StringUtils.hasText(conversationId) ? conversationId : chainId;

        long start = System.currentTimeMillis();
        List<ChainStage> stages = new ArrayList<>();
        boolean success = true;
        String errorMessage = null;
        String previousOutput = null;

        for (int i = 0; i < agents.size(); i++) {
            Agent agent = agents.get(i);
            AgentContext context = buildContext(sessionId, chainId, userId, agent,
                    i == 0 ? userInput : buildStageInput(userInput, agents.get(i - 1), previousOutput));

            long stageStart = System.currentTimeMillis();
            RuntimeResult result = executeQuietly(agent, context, i);
            long duration = System.currentTimeMillis() - stageStart;

            boolean stageSuccess = Boolean.TRUE.equals(result.getSuccess());
            String output = stageSuccess ? toText(result.getData()) : null;
            stages.add(new ChainStage(i, agent.getId(), agent.getName(), context.getTraceId(),
                    stageSuccess, output, result.getErrorMessage(), duration));

            if (!stageSuccess) {
                success = false;
                errorMessage = "阶段 " + (i + 1) + "（" + agent.getName() + "）失败："
                        + (result.getErrorMessage() == null ? "未知原因" : result.getErrorMessage());
                log.warn("协作链在阶段 {} 中止: chainId={}, agent={}, error={}",
                        i + 1, chainId, agent.getName(), result.getErrorMessage());
                // 串行依赖：前一个阶段没产出，后面的输入无从谈起
                break;
            }
            previousOutput = output;
        }

        long total = System.currentTimeMillis() - start;
        log.info("协作链完成: chainId={}, stages={}/{}, success={}, duration={}ms",
                chainId, stages.size(), agents.size(), success, total);
        return new ChainResult(chainId, success, errorMessage, total, List.copyOf(stages));
    }

    private AgentContext buildContext(String sessionId, String chainId, String userId,
                                      Agent agent, String userInput) {
        AgentContext context = new AgentContext();
        context.setConversationId(sessionId);
        context.setChainId(chainId);
        context.setUserInput(userInput);
        context.setState(State.CREATED);
        context.setAgentId(agent.getId());
        context.setUserId(userId);
        context.setSource("CHAIN");
        context.setTraceId(UUID.randomUUID().toString());
        return context;
    }

    /**
     * 阶段输入模板
     * <p>
     * 明确三件事：用户最初要什么、上游给了什么、这一步该做什么。
     * 「不要重复查询」这句是有必要的——规划模型看到指标数据时很容易再查一遍。
     */
    private String buildStageInput(String userInput, Agent previous, String previousOutput) {
        return """
                [用户原始请求]
                %s

                [上游 Agent「%s」的输出]
                %s

                [你的任务]
                基于以上结果完成你的职责。上游已经查过的数据不要重复查询；
                确实缺少必要信息时再调用工具。
                """.formatted(userInput, previous.getName(),
                previousOutput == null ? "（上游未产生文本输出）" : previousOutput);
    }

    private RuntimeResult executeQuietly(Agent agent, AgentContext context, int index) {
        try {
            return agentRuntime.execute(agent, context);
        } catch (Exception e) {
            // Runtime 本身不抛异常；这里只是防止某个阶段把整条链带崩
            log.error("协作阶段 {} 执行异常: agent={}", index + 1, agent.getName(), e);
            RuntimeResult failed = new RuntimeResult();
            failed.setSuccess(false);
            failed.setErrorMessage(e.getMessage());
            return failed;
        }
    }

    /**
     * 指定了 agentIds 就按给定顺序；没指定则取当前用户可见的前两个，便于演示直接跑通
     * <p>
     * 可见范围在这里再校验一次，而不是只依赖 Controller：
     * 协作链是「拿别人 ID 就能拼」的典型入口，多一层校验的成本很低。
     */
    private List<Agent> resolveAgents(List<Long> agentIds) {
        UserPrincipal principal = UserContext.current();
        // null 表示「没有登录态」（直接调用 Service 的单测 / 内部任务），此时退回按 ID 取，
        // 权限边界由 HTTP 入口保证；有登录态时严格按可见范围过滤。
        List<Agent> visible = principal == null ? null
                : (principal.isAdmin() ? agentService.list() : agentService.listVisibleTo(principal.id()));

        if (agentIds == null || agentIds.isEmpty()) {
            List<Agent> pool = visible != null ? visible : agentService.list();
            if (pool.size() < MIN_AGENTS) {
                throw new BusinessException(400,
                        "串行协作至少需要两个 Agent，当前可见 " + pool.size() + " 个，请先创建");
            }
            return List.copyOf(pool.subList(0, MIN_AGENTS));
        }
        if (agentIds.size() < MIN_AGENTS) {
            throw new BusinessException(400, "agentIds 至少包含两个 Agent");
        }
        if (agentIds.size() > MAX_STAGES) {
            throw new BusinessException(400, "串行协作最多 " + MAX_STAGES + " 个 Agent");
        }

        Map<Long, Agent> visibleById = visible == null ? Map.of() : visible.stream()
                .collect(Collectors.toMap(Agent::getId, agent -> agent, (a, b) -> a));

        List<Agent> agents = new ArrayList<>(agentIds.size());
        for (Long id : agentIds) {
            Agent agent = visible == null ? agentService.getById(id) : visibleById.get(id);
            if (agent == null) {
                // 不区分「不存在」与「无权」：两者的对外表现应当一致
                throw new BusinessException(404, "Agent 不存在: " + id);
            }
            agents.add(agent);
        }
        return agents;
    }

    /**
     * 阶段输出统一转文本：RuntimeResult.data 可能是 String（作答）或 Map（工具结果）
     */
    private String toText(Object data) {
        if (data == null) {
            return null;
        }
        if (data instanceof String text) {
            return text;
        }
        try {
            return objectMapper.writeValueAsString(data);
        } catch (Exception e) {
            return String.valueOf(data);
        }
    }
}
