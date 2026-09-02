package com.example.miniaagent.memory.infrastructure.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.miniaagent.memory.Message;
import org.apache.ibatis.annotations.Mapper;

/**
 * 消息数据访问接口（MyBatis Mapper）
 * <p>
 * 继承 MyBatis-Plus BaseMapper，提供 message 表的 CRUD 操作。
 */
@Mapper
public interface MessageMapper extends BaseMapper<Message> {
}
