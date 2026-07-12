package com.example.miniaagent.agent.infrastructure.repository;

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
    public Agent save(Agent agent) {
        log.debug("Saving Agent: {}", agent.getName());
        agentMapper.insert(agent);
        return agent;
    }

    @Override
    public Agent update(Agent agent) {
        log.debug("Updating Agent: {}", agent.getId());
        agentMapper.updateById(agent);
        return agent;
    }

    @Override
    public void deleteById(Long id) {
        log.debug("Deleting Agent by id: {}", id);
        agentMapper.deleteById(id);
    }
}