package com.example.miniaagent.trace.infrastructure.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.miniaagent.trace.domain.ExecutionTrace;
import org.apache.ibatis.annotations.Mapper;

/**
 * 执行轨迹汇总表访问接口（MyBatis Mapper）
 */
@Mapper
public interface ExecutionTraceMapper extends BaseMapper<ExecutionTrace> {
}
