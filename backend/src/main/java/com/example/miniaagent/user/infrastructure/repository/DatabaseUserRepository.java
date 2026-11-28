package com.example.miniaagent.user.infrastructure.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.miniaagent.user.domain.User;
import com.example.miniaagent.user.domain.repository.UserRepository;
import com.example.miniaagent.user.infrastructure.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * 用户仓储的数据库实现（MyBatis-Plus）
 */
@Slf4j
@Repository
@RequiredArgsConstructor
public class DatabaseUserRepository implements UserRepository {

    private final UserMapper userMapper;

    @Override
    public Optional<User> findById(Long id) {
        return Optional.ofNullable(userMapper.selectById(id));
    }

    @Override
    public Optional<User> findByUsername(String username) {
        if (username == null || username.isBlank()) {
            return Optional.empty();
        }
        // 用 eq 而不是 like：登录名是精确匹配，LIKE 会让 admin 命中 admin2
        return Optional.ofNullable(userMapper.selectOne(new LambdaQueryWrapper<User>()
                .eq(User::getUsername, username)
                .last("LIMIT 1")));
    }

    @Override
    public User save(User user) {
        userMapper.insert(user);
        return user;
    }

    @Override
    public int update(User user) {
        return userMapper.updateById(user);
    }
}
