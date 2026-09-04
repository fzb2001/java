package com.example.miniaagent.toolcalling.builtin;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.miniaagent.device.Device;
import com.example.miniaagent.device.infrastructure.mapper.DeviceMapper;
import com.example.miniaagent.toolcalling.Tool;
import com.example.miniaagent.toolcalling.ToolDefinition;
import com.example.miniaagent.toolcalling.ToolResult;
import com.example.miniaagent.toolcalling.ToolType;
import lombok.extern.slf4j.Slf4j;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 查询设备状态 Tool（V1 数据来自数据库 device 表）
 * <p>
 * code: get_device_status
 * <p>
 * 输入：deviceId（设备唯一标识）
 * 输出：{ deviceId, name, type, location, status, load }
 */
@Slf4j
public class GetDeviceStatusTool implements Tool {

    private static final String INPUT_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "deviceId": {
                  "type": "string",
                  "description": "设备唯一标识"
                }
              },
              "required": ["deviceId"]
            }
            """;

    private final DeviceMapper deviceMapper;

    public GetDeviceStatusTool(DeviceMapper deviceMapper) {
        this.deviceMapper = deviceMapper;
    }

    @Override
    public ToolDefinition getDefinition() {
        ToolDefinition def = new ToolDefinition();
        def.setCode("get_device_status");
        def.setName("Get Device Status");
        def.setType(ToolType.QUERY);
        def.setDescription(
                "查询指定设备当前运行状态，包括设备状态（RUNNING/STOPPED/FAULT）、当前负载、类型和位置。"
                + "当用户需要了解某个设备当前是否运行、当前负载等实时状态时使用此工具。");
        def.setInputSchema(INPUT_SCHEMA);
        return def;
    }

    @Override
    public ToolResult execute(Map<String, Object> arguments) {
        Object deviceIdObj = arguments == null ? null : arguments.get("deviceId");
        if (deviceIdObj == null || String.valueOf(deviceIdObj).isBlank()) {
            return ToolResult.failed("参数错误：缺少 deviceId");
        }
        String deviceId = String.valueOf(deviceIdObj).trim();
        log.info("GetDeviceStatusTool executing: deviceId={}", deviceId);

        Device device = deviceMapper.selectOne(new LambdaQueryWrapper<Device>()
                .eq(Device::getDeviceId, deviceId));
        if (device == null) {
            return ToolResult.failed("Device " + deviceId + " not found");
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("deviceId", device.getDeviceId());
        data.put("name", device.getDeviceName());
        data.put("type", device.getDeviceType());
        data.put("location", device.getLocation());
        data.put("status", device.getStatus());
        data.put("load", device.getLoadRate() == null ? 0 : device.getLoadRate());
        return ToolResult.success(data);
    }
}
