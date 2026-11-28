package com.example.miniaagent.agent.service;

import com.example.miniaagent.agent.domain.Agent;

import java.util.List;

/**
 * Agent 服务接口
 * <p>
 * 领域服务层，定义 Agent 的业务操作。
 * 通过 AgentRepository 访问数据，不直接依赖数据库实现。
 */
public interface AgentService {

    /**
     * 创建 Agent
     *
     * @param agent Agent 实例
     * @return 创建后的 Agent
     */
    Agent create(Agent agent);

    /**
     * 根据 ID 查询 Agent
     *
     * @param id Agent ID
     * @return Agent 实例，如果不存在则返回 null
     */
    Agent getById(Long id);

    /**
     * 查询所有 Agent
     *
     * @return Agent 列表
     */
    List<Agent> list();

    /**
     * 查询某用户可见的 Agent（自己的 + 平台内置）
     *
     * @param ownerId 用户 ID
     * @return Agent 列表
     */
    List<Agent> listVisibleTo(Long ownerId);

    /**
     * 更新 Agent
     *
     * @param agent Agent 实例
     * @return 更新后的 Agent
     * @throws com.example.miniaagent.common.exception.BusinessException 记录不存在时抛出 404
     */
    Agent update(Agent agent);

    /**
     * 根据 ID 删除 Agent
     *
     * @param id Agent ID
     * @throws com.example.miniaagent.common.exception.BusinessException 记录不存在时抛出 404
     */
    void deleteById(Long id);
}