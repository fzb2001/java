package com.example.miniaagent.system.domain.repository;

import com.example.miniaagent.system.domain.entity.SystemUser;

import java.util.List;
import java.util.Optional;

/**
 * SystemUser 仓储接口
 * <p>
 * 领域层抽象，定义 SystemUser 的数据访问契约。
 * 业务层只依赖此接口，不关心具体实现。
 * <p>
 * 支持多种实现方式：
 * - 数据库实现（基于 SystemUserMapper）
 * - Redis 实现（RedisSystemUserRepository）
 */
public interface SystemUserRepository {

    /**
     * 根据 ID 查询用户
     *
     * @param id 用户 ID
     * @return 用户实例，如果不存在则返回 empty
     */
    Optional<SystemUser> findById(Long id);

    /**
     * 查询所有用户
     *
     * @return 用户列表
     */
    List<SystemUser> findAll();

    /**
     * 保存用户
     *
     * @param user 用户实例
     * @return 保存后的用户
     */
    SystemUser save(SystemUser user);

    /**
     * 更新用户
     *
     * @param user 用户实例
     * @return 更新后的用户
     */
    SystemUser update(SystemUser user);

    /**
     * 根据 ID 删除用户
     *
     * @param id 用户 ID
     */
    void deleteById(Long id);
}