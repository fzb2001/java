package com.example.miniaagent.system.service;

import com.example.miniaagent.system.domain.entity.SystemUser;

import java.util.List;

/**
 * SystemUser 服务接口
 * <p>
 * 领域服务层，定义 SystemUser 的业务操作。
 * 通过 SystemUserRepository 访问数据，不直接依赖数据库实现。
 */
public interface SystemUserService {

    /**
     * 创建用户
     *
     * @param user 用户实例
     * @return 创建后的用户
     */
    SystemUser create(SystemUser user);

    /**
     * 根据 ID 查询用户
     *
     * @param id 用户 ID
     * @return 用户实例，如果不存在则返回 null
     */
    SystemUser getById(Long id);

    /**
     * 查询所有用户
     *
     * @return 用户列表
     */
    List<SystemUser> list();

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