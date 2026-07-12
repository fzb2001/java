package com.example.miniaagent.system.infrastructure.repository;

import com.example.miniaagent.system.domain.entity.SystemUser;
import com.example.miniaagent.system.domain.repository.SystemUserRepository;
import com.example.miniaagent.system.infrastructure.mapper.SystemUserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * SystemUser 仓储的数据库实现
 * <p>
 * 基于 MyBatis-Plus 的数据库实现，是 SystemUserRepository 的一种实现方式。
 * <p>
 * 未来可以新增：
 * - RedisSystemUserRepository
 * 等多种实现，业务层无需修改。
 */
@Slf4j
@Repository
@RequiredArgsConstructor
public class DatabaseSystemUserRepository implements SystemUserRepository {

    private final SystemUserMapper systemUserMapper;

    @Override
    public Optional<SystemUser> findById(Long id) {
        log.debug("Finding SystemUser by id: {}", id);
        SystemUser user = systemUserMapper.selectById(id);
        return Optional.ofNullable(user);
    }

    @Override
    public List<SystemUser> findAll() {
        log.debug("Finding all SystemUsers");
        return systemUserMapper.selectList(null);
    }

    @Override
    public SystemUser save(SystemUser user) {
        log.debug("Saving SystemUser: {}", user.getUsername());
        systemUserMapper.insert(user);
        return user;
    }

    @Override
    public SystemUser update(SystemUser user) {
        log.debug("Updating SystemUser: {}", user.getId());
        systemUserMapper.updateById(user);
        return user;
    }

    @Override
    public void deleteById(Long id) {
        log.debug("Deleting SystemUser by id: {}", id);
        systemUserMapper.deleteById(id);
    }
}