package com.example.miniaagent.memory.node;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.agent.domain.ConversationTurn;
import com.example.miniaagent.memory.service.MemoryService;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import com.example.miniaagent.runtime.pipeline.PipelineNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 记忆加载节点
 * <p>
 * Pipeline 的第一个节点（@Order(0)），在 Planner 之前做两件事：
 * <ol>
 *   <li>把会话最近 N 条消息写入 {@link AgentContext#getConversationHistory()}，供 Planner 与作答节点使用；</li>
 *   <li>把会话里已经确定的「事实」放入 RuntimeData（当前只有 serverId），供计划里的 {@code $.serverId} 解析。</li>
 * </ol>
 * <p>
 * 为什么要带事实：RuntimeData 是**执行级**的，上一轮的结果不会自动带过来。而模型习惯写
 * {@code "serverId":"$.serverId"}，取不到值时工具会静默退回默认服务器——用户看到的就是
 * 「追问同一台机器，回答却换了机器」。这里把当前轮提到的服务器（其次取历史里最近提到的）
 * 作为会话事实放进 RuntimeData，让 {@code $.serverId} 能解析到正确目标。
 * <p>
 * 只读取，不写入数据库；conversationId 为空时直接跳过，
 * 保证不带会话的调用（如测试、内部任务）行为与改造前一致。
 * <p>
 * 符合 AP-019: AgentContext 不是长期存储（本节点只读会话，不写库）
 * 符合 AP-012: Context 负责数据共享（节点之间只通过 AgentContext 交换数据）
 */
@Slf4j
@Component
@Order(0)
@RequiredArgsConstructor
public class MemoryLoadNode implements PipelineNode {

    /**
     * RuntimeData 中保存服务器标识的键，与 Tool 的入参名一致
     */
    private static final String SERVER_ID_KEY = "serverId";

    /**
     * 服务器标识形如 server-001
     */
    private static final Pattern SERVER_ID_PATTERN =
            Pattern.compile("server-[0-9A-Za-z]+", Pattern.CASE_INSENSITIVE);

    private final MemoryService memoryService;

    @Override
    public RuntimeResult execute(Agent agent, AgentContext context, RuntimeResult result) {
        String conversationId = context.getConversationId();
        if (!StringUtils.hasText(conversationId)) {
            log.debug("无 conversationId，跳过记忆加载");
            return result;
        }

        List<ConversationTurn> window = memoryService.loadWindow(conversationId);
        context.setConversationHistory(window);
        seedConversationFacts(context, window);
        log.info("记忆加载完成: conversationId={}, 历史消息={} 条", conversationId, window.size());
        return result;
    }

    /**
     * 把会话事实写入 RuntimeData
     * <p>
     * 优先级：本轮用户输入 > 历史里最近一条用户消息。当前轮优先，是为了让
     * 「这次看 server-002」能覆盖上一轮的 server-003。
     * 已存在时不覆盖（例如调用方显式传了 variables）。
     */
    private void seedConversationFacts(AgentContext context, List<ConversationTurn> window) {
        if (context.getRuntimeData().containsKey(SERVER_ID_KEY)) {
            return;
        }

        String serverId = extractServerId(context.getUserInput());
        if (serverId == null) {
            for (int i = window.size() - 1; i >= 0; i--) {
                ConversationTurn turn = window.get(i);
                if (turn == null || !"user".equalsIgnoreCase(turn.role())) {
                    continue;
                }
                serverId = extractServerId(turn.content());
                if (serverId != null) {
                    break;
                }
            }
        }

        if (serverId != null) {
            context.getRuntimeData().put(SERVER_ID_KEY, serverId);
            log.info("会话事实: 本轮目标服务器={}", serverId);
        }
    }

    private String extractServerId(String text) {
        if (!StringUtils.hasText(text)) {
            return null;
        }
        Matcher matcher = SERVER_ID_PATTERN.matcher(text);
        return matcher.find() ? matcher.group() : null;
    }

    @Override
    public String getName() {
        return "MemoryLoadNode";
    }
}
