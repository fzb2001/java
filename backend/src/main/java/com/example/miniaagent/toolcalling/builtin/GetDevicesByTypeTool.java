package com.example.miniaagent.toolcalling.builtin;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.miniaagent.device.Device;
import com.example.miniaagent.device.infrastructure.mapper.DeviceMapper;
import com.example.miniaagent.toolcalling.Tool;
import com.example.miniaagent.toolcalling.ToolDefinition;
import com.example.miniaagent.toolcalling.ToolResult;
import com.example.miniaagent.toolcalling.ToolType;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 按设备类型查询设备列表 Tool（数据来自数据库 device 表）
 * <p>
 * code: get_devices_by_type
 * <p>
 * 输入：deviceType（设备类型，如 CHILLER / PUMP / UPS / CRAC）
 * 输出：该类型下所有设备的列表 [{ deviceId, name, type, location, status, load }, ...]
 */
@Slf4j
public class GetDevicesByTypeTool implements Tool {

    private static final String INPUT_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "deviceType": {
                  "type": "string",
                  "description": "设备类型，如 CHILLER（冷机）/ PUMP（水泵）/ UPS / CRAC（精密空调）"
                }
              },
              "required": ["deviceType"]
            }
            """;

    private final DeviceMapper deviceMapper;

    public GetDevicesByTypeTool(DeviceMapper deviceMapper) {
        this.deviceMapper = deviceMapper;
    }

    @Override
    public ToolDefinition getDefinition() {
        ToolDefinition def = new ToolDefinition();
        def.setCode("get_devices_by_type");
        def.setName("Get Devices By Type");
        def.setType(ToolType.QUERY);
        def.setDescription(
                "按设备类型查询设备列表，返回该类型下所有设备的状态与负载。"
                + "当用户需要了解某一类设备（如所有冷机、所有水泵）的整体情况、或比较同类设备时使用此工具。");
        def.setInputSchema(INPUT_SCHEMA);
        return def;
    }

    @Override
    public ToolResult execute(Map<String, Object> arguments) {
        Object typeObj = arguments == null ? null : arguments.get("deviceType");
        if (typeObj == null || String.valueOf(typeObj).isBlank()) {
            return ToolResult.failed("参数错误：缺少 deviceType");
        }
        String deviceType = String.valueOf(typeObj).trim().toUpperCase();
        log.info("GetDevicesByTypeTool executing: deviceType={}", deviceType);

        List<Device> devices = deviceMapper.selectList(new LambdaQueryWrapper<Device>()
                .eq(Device::getDeviceType, deviceType)
                .orderByAsc(Device::getDeviceId));

        List<Map<String, Object>> result = new ArrayList<>();
        for (Device device : devices) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("deviceId", device.getDeviceId());
            item.put("name", device.getDeviceName());
            item.put("type", device.getDeviceType());
            item.put("location", device.getLocation());
            item.put("status", device.getStatus());
            item.put("load", device.getLoadRate() == null ? 0 : device.getLoadRate());
            result.add(item);
        }
        return ToolResult.success(result);
    }
}
