package com.example.miniaagent.agent.service.impl;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.repository.AgentRepository;
import com.example.miniaagent.agent.service.AgentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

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
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AgentServiceImpl implements AgentService {

    private final AgentRepository agentRepository;

    @Override
    public Agent create(Agent agent) {
        log.info("Creating Agent: {}", agent.getName());
        return agentRepository.save(agent);
    }

    @Override
    public Agent getById(Long id) {
        log.info("Getting Agent by id: {}", id);
        return agentRepository.findById(id).orElse(null);
    }

    @Override
    public List<Agent> list() {
        log.info("Listing all Agents");
        return agentRepository.findAll();
    }

    @Override
    public Agent update(Agent agent) {
        log.info("Updating Agent: {}", agent.getId());
        return agentRepository.update(agent);
    }

    @Override
    public void deleteById(Long id) {
        log.info("Deleting Agent by id: {}", id);
        agentRepository.deleteById(id);
    }
}