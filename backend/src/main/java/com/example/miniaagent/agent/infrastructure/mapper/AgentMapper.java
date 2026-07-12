package com.example.miniaagent.agent.infrastructure.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.miniaagent.agent.domain.Agent;
import org.apache.ibatis.annotations.Mapper;

/**
 * Agent 数据访问接口（MyBatis Mapper）
 * <p>
 * 基础设施层，直接操作数据库。
 * 继承 MyBatis-Plus 的 BaseMapper，提供 Agent 表的 CRUD 操作。
 */
@Mapper
public interface AgentMapper extends BaseMapper<Agent> {
}