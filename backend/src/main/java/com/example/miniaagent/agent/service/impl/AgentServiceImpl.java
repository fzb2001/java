package com.example.miniaagent.agent.service.impl;

import com.example.miniaagent.agent.cache.AgentCache;
import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.repository.AgentRepository;
import com.example.miniaagent.agent.service.AgentService;
import com.example.miniaagent.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Agent 服务实现类
 * <p>
 * 通过 AgentRepository 接口访问数据，不直接依赖数据库实现。
 * <p>
 * 业务层只依赖 Repository 接口，不关心具体的数据存储方式：
 * - 数据库（DatabaseAgentRepository）
 * - Redis（RedisAgentRepository）
 * - Git（GitAgentRepository）
 * - YAML（YamlAgentRepository）
 * <p>
 * 事务边界约定：写操作统一在 Service 层标注 {@code @Transactional}，
 * 单语句写入同样保持该约定，后续出现多步写操作时无需再改调用链。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AgentServiceImpl implements AgentService {

    private final AgentRepository agentRepository;
    private final AgentCache agentCache;

    @Override
    @Transactional
    public Agent create(Agent agent) {
        log.info("创建 Agent: {}", agent.getName());
        LocalDateTime now = LocalDateTime.now();
        agent.setCreateTime(now);
        agent.setUpdateTime(now);
        return agentRepository.save(agent);
    }

    @Override
    public Agent getById(Long id) {
        log.debug("查询 Agent: id={}", id);
        return agentCache.find(id)
                .orElseGet(() -> agentRepository.findById(id)
                        .map(agent -> {
                            agentCache.put(agent);
                            return agent;
                        })
                        .orElse(null));
    }

    @Override
    public List<Agent> list() {
        log.debug("查询 Agent 列表");
        return agentRepository.findAll();
    }

    @Override
    public List<Agent> listVisibleTo(Long ownerId) {
        log.debug("查询用户可见 Agent: ownerId={}", ownerId);
        return agentRepository.findVisibleTo(ownerId);
    }

    @Override
    @Transactional
    public Agent update(Agent agent) {
        log.info("更新 Agent: id={}", agent.getId());
        agent.setUpdateTime(LocalDateTime.now());
        agentRepository.update(agent);
        // 先失效再回读：回读走仓储不受缓存影响，但其他读者必须看到新值
        agentCache.evict(agent.getId());
        // 回读更新后的记录：既保证 VO 字段（createTime 等）完整，也判定记录是否真的存在
        return agentRepository.findById(agent.getId())
                .orElseThrow(() -> new BusinessException(404, "Agent 不存在"));
    }

    @Override
    @Transactional
    public void deleteById(Long id) {
        log.info("删除 Agent: id={}", id);
        if (agentRepository.deleteById(id) == 0) {
            throw new BusinessException(404, "Agent 不存在");
        }
        // 删除后不留墓碑键：下次查询会直接 404，而不是拿到缓存的已删对象
        agentCache.evict(id);
    }
}