package com.example.miniaagent.toolcalling.config;

import com.example.miniaagent.device.infrastructure.mapper.DeviceMapper;
import com.example.miniaagent.toolcalling.DefaultToolRegistry;
import com.example.miniaagent.toolcalling.ToolRegistry;
import com.example.miniaagent.toolcalling.builtin.GetDeviceStatusTool;
import com.example.miniaagent.toolcalling.builtin.GetDevicesByTypeTool;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Tool 手动注册配置（V1）
 * <p>
 * 不做自动扫描 / SPI / 插件，注册必须显式发生。
 * 新增 Tool 时在此处 register 即可。
 */
@Slf4j
@Configuration
public class ToolCallingConfig {

    @Bean
    public ToolRegistry toolRegistry(DeviceMapper deviceMapper) {
        DefaultToolRegistry registry = new DefaultToolRegistry();
        registry.register(new GetDeviceStatusTool(deviceMapper));
        registry.register(new GetDevicesByTypeTool(deviceMapper));
        log.info("Tool registry initialized with {} tool(s)", registry.getDefinitions().size());
        return registry;
    }
}
