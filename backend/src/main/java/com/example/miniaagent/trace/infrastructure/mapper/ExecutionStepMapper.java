package com.example.miniaagent.trace.infrastructure.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.miniaagent.trace.domain.ExecutionStep;
import org.apache.ibatis.annotations.Mapper;

/**
 * 执行步骤轨迹表访问接口（MyBatis Mapper）
 */
@Mapper
public interface ExecutionStepMapper extends BaseMapper<ExecutionStep> {
}
