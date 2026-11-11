package com.example.miniaagent.memory.domain.repository;

import com.example.miniaagent.memory.domain.Conversation;

import java.util.Optional;

/**
 * 会话仓储
 * <p>
 * 领域层抽象，基础设施层提供 MySQL 实现；后续可扩展 Redis 等实现而不影响业务层。
 */
public interface ConversationRepository {

    /**
     * 按 ID 查询会话
     *
     * @param id 会话 ID
     * @return 会话，不存在返回 Optional.empty()
     */
    Optional<Conversation> findById(String id);

    /**
     * 新增会话
     *
     * @param conversation 会话
     */
    void insert(Conversation conversation);

    /**
     * 更新会话（按主键）
     *
     * @param conversation 会话
     * @return 影响行数
     */
    int update(Conversation conversation);
}
