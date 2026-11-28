package com.example.miniaagent.agent.cache;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.cache.CacheKeys;
import com.example.miniaagent.cache.CacheProperties;
import com.example.miniaagent.cache.RedisCache;
import com.fasterxml.jackson.core.type.TypeReference;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;

/**
 * Agent 元数据缓存
 * <p>
 * 收益点：一次执行里 Agent 会被读 2-3 次（权限校验、Runtime 取提示词、编排取名字），
 * 而这些字段几乎不变，缓存能把重复查询消掉。
 * <p>
 * 前提：Agent 实例在运行期只读。若将来有人在执行链里改 Agent 对象，
 * 必须改成「每次从缓存取副本」，否则会污染其他请求。
 */
@Component
@RequiredArgsConstructor
public class AgentCache {

    private static final TypeReference<Agent> AGENT = new TypeReference<>() {
    };

    private final RedisCache cache;
    private final CacheKeys keys;
    private final CacheProperties properties;

    /**
     * 读缓存
     *
     * @param agentId Agent ID
     * @return Agent；未命中返回 empty
     */
    public Optional<Agent> find(Long agentId) {
        if (agentId == null) {
            return Optional.empty();
        }
        return cache.get(keys.agent(agentId), AGENT);
    }

    /**
     * 写缓存
     *
     * @param agent Agent
     */
    public void put(Agent agent) {
        if (agent == null || agent.getId() == null) {
            return;
        }
        cache.put(keys.agent(agent.getId()), agent,
                Duration.ofMinutes(properties.getAgentTtlMinutes()));
    }

    /**
     * 失效
     *
     * @param agentId Agent ID
     */
    public void evict(Long agentId) {
        if (agentId != null) {
            cache.evict(keys.agent(agentId));
        }
    }
}
