package com.example.miniaagent.memory.infrastructure.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.miniaagent.memory.domain.Conversation;
import org.apache.ibatis.annotations.Mapper;

/**
 * 会话数据访问接口（MyBatis Mapper）
 */
@Mapper
public interface ConversationMapper extends BaseMapper<Conversation> {
}
