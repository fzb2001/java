package com.example.miniaagent.agent.infrastructure.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.repository.AgentRepository;
import com.example.miniaagent.agent.infrastructure.mapper.AgentMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Agent 仓储的数据库实现
 * <p>
 * 基于 MyBatis-Plus 的数据库实现，是 AgentRepository 的一种实现方式。
 * <p>
 * 未来可以新增：
 * - RedisAgentRepository
 * - GitAgentRepository
 * - YamlAgentRepository
 * 等多种实现，业务层无需修改。
 */
@Slf4j
@Repository
@RequiredArgsConstructor
public class DatabaseAgentRepository implements AgentRepository {

    private final AgentMapper agentMapper;

    @Override
    public Optional<Agent> findById(Long id) {
        log.debug("Finding Agent by id: {}", id);
        Agent agent = agentMapper.selectById(id);
        return Optional.ofNullable(agent);
    }

    @Override
    public List<Agent> findAll() {
        log.debug("Finding all Agents");
        return agentMapper.selectList(null);
    }

    @Override
    public List<Agent> findVisibleTo(Long ownerId) {
        log.debug("Finding Agents visible to owner: {}", ownerId);
        if (ownerId == null) {
            return List.of();
        }
        // 括号必须显式加：or 与 eq 直接拼接会变成 owner_id = ? OR owner_id IS NULL AND ...
        return agentMapper.selectList(new LambdaQueryWrapper<Agent>()
                .and(w -> w.eq(Agent::getOwnerId, ownerId).or().isNull(Agent::getOwnerId))
                .orderByAsc(Agent::getId));
    }

    @Override
    public Agent save(Agent agent) {
        log.debug("Saving Agent: {}", agent.getName());
        agentMapper.insert(agent);
        return agent;
    }

    @Override
    public int update(Agent agent) {
        log.debug("Updating Agent: {}", agent.getId());
        return agentMapper.updateById(agent);
    }

    @Override
    public int deleteById(Long id) {
        log.debug("Deleting Agent by id: {}", id);
        return agentMapper.deleteById(id);
    }
}