package com.example.miniaagent.agent.domain.repository;

import com.example.miniaagent.agent.domain.Agent;

import java.util.List;
import java.util.Optional;

/**
 * Agent 仓储接口
 * <p>
 * 领域层抽象，定义 Agent 的数据访问契约。
 * Runtime 和业务层只依赖此接口，不关心具体实现。
 * <p>
 * 支持多种实现方式：
 * - 数据库实现（基于 AgentMapper）
 * - Redis 实现（RedisAgentRepository）
 * - Git 实现（GitAgentRepository）
 * - YAML 实现（YamlAgentRepository）
 */
public interface AgentRepository {

    /**
     * 根据 ID 查询 Agent
     *
     * @param id Agent ID
     * @return Agent 实例，如果不存在则返回 empty
     */
    Optional<Agent> findById(Long id);

    /**
     * 查询所有 Agent
     *
     * @return Agent 列表
     */
    List<Agent> findAll();

    /**
     * 查询某用户可见的 Agent：自己创建的 + 平台内置（owner 为空）
     *
     * @param ownerId 用户 ID
     * @return Agent 列表
     */
    List<Agent> findVisibleTo(Long ownerId);

    /**
     * 保存 Agent
     *
     * @param agent Agent 实例
     * @return 保存后的 Agent
     */
    Agent save(Agent agent);

    /**
     * 更新 Agent
     *
     * @param agent Agent 实例
     * @return 受影响行数
     */
    int update(Agent agent);

    /**
     * 根据 ID 删除 Agent
     *
     * @param id Agent ID
     * @return 受影响行数
     */
    int deleteById(Long id);
}