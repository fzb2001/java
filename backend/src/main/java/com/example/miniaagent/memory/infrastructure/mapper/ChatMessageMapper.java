package com.example.miniaagent.memory.infrastructure.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.miniaagent.memory.domain.ChatMessage;
import org.apache.ibatis.annotations.Mapper;

/**
 * 会话消息数据访问接口（MyBatis Mapper）
 */
@Mapper
public interface ChatMessageMapper extends BaseMapper<ChatMessage> {
}
