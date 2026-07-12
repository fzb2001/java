package com.example.miniaagent.system.service.impl;

import com.example.miniaagent.system.domain.entity.SystemUser;
import com.example.miniaagent.system.domain.repository.SystemUserRepository;
import com.example.miniaagent.system.service.SystemUserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * SystemUser 服务实现类
 * <p>
 * 通过 SystemUserRepository 接口访问数据，不直接依赖数据库实现。
 * <p>
 * 业务层只依赖 Repository 接口，不关心具体的数据存储方式：
 * - 数据库（DatabaseSystemUserRepository）
 * - Redis（RedisSystemUserRepository）
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SystemUserServiceImpl implements SystemUserService {

    private final SystemUserRepository systemUserRepository;

    @Override
    public SystemUser create(SystemUser user) {
        log.info("Creating SystemUser: {}", user.getUsername());
        return systemUserRepository.save(user);
    }

    @Override
    public SystemUser getById(Long id) {
        log.info("Getting SystemUser by id: {}", id);
        return systemUserRepository.findById(id).orElse(null);
    }

    @Override
    public List<SystemUser> list() {
        log.info("Listing all SystemUsers");
        return systemUserRepository.findAll();
    }

    @Override
    public SystemUser update(SystemUser user) {
        log.info("Updating SystemUser: {}", user.getId());
        return systemUserRepository.update(user);
    }

    @Override
    public void deleteById(Long id) {
        log.info("Deleting SystemUser by id: {}", id);
        systemUserRepository.deleteById(id);
    }
}