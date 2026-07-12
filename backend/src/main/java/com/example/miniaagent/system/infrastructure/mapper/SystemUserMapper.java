package com.example.miniaagent.system.infrastructure.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.miniaagent.system.domain.entity.SystemUser;
import org.apache.ibatis.annotations.Mapper;

/**
 * SystemUser 数据访问接口（MyBatis Mapper）
 * <p>
 * 基础设施层，直接操作数据库。
 * 继承 MyBatis-Plus 的 BaseMapper，提供用户表的 CRUD 操作。
 */
@Mapper
public interface SystemUserMapper extends BaseMapper<SystemUser> {
}