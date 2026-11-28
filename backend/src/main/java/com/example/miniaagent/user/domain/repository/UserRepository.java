package com.example.miniaagent.user.domain.repository;

import com.example.miniaagent.user.domain.User;

import java.util.Optional;

/**
 * 用户仓储
 * <p>
 * 领域层抽象，基础设施层给出 MySQL 实现。
 * 业务层只依赖本接口，将来换存储（或加缓存）不影响注册登录逻辑。
 */
public interface UserRepository {

    /**
     * 按 ID 查询
     *
     * @param id 用户 ID
     * @return 用户，不存在返回 empty
     */
    Optional<User> findById(Long id);

    /**
     * 按登录名查询（大小写敏感由数据库排序规则决定，当前 utf8mb4_unicode_ci 不区分大小写）
     *
     * @param username 登录名
     * @return 用户，不存在返回 empty
     */
    Optional<User> findByUsername(String username);

    /**
     * 新增用户
     *
     * @param user 用户
     * @return 带自增 ID 的用户
     */
    User save(User user);

    /**
     * 更新用户（按主键，null 字段不覆盖）
     *
     * @param user 用户
     * @return 影响行数
     */
    int update(User user);
}
