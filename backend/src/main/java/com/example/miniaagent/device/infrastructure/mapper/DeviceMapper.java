package com.example.miniaagent.device.infrastructure.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.miniaagent.device.Device;
import org.apache.ibatis.annotations.Mapper;

/**
 * 设备数据访问接口（MyBatis Mapper）
 */
@Mapper
public interface DeviceMapper extends BaseMapper<Device> {
}
