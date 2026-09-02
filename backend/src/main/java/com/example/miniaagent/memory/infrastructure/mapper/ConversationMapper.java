package com.example.miniaagent.memory.infrastructure.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.miniaagent.memory.Conversation;
import org.apache.ibatis.annotations.Mapper;

/**
 * 会话数据访问接口（MyBatis Mapper）
 * <p>
 * 继承 MyBatis-Plus BaseMapper，提供 conversation 表的 CRUD 操作。
 */
@Mapper
public interface ConversationMapper extends BaseMapper<Conversation> {
}
