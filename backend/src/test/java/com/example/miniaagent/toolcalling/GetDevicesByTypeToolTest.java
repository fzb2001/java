package com.example.miniaagent.toolcalling;

import com.example.miniaagent.device.Device;
import com.example.miniaagent.device.infrastructure.mapper.DeviceMapper;
import com.example.miniaagent.toolcalling.builtin.GetDevicesByTypeTool;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * GetDevicesByTypeTool 单元测试（Mock DeviceMapper）
 */
class GetDevicesByTypeToolTest {

    private DeviceMapper mapper = mock(DeviceMapper.class);

    private Device device(String id, String type, String status, double load) {
        Device d = new Device();
        d.setDeviceId(id);
        d.setDeviceName(id + "名称");
        d.setDeviceType(type);
        d.setLocation("3F机房");
        d.setStatus(status);
        d.setLoadRate(BigDecimal.valueOf(load));
        return d;
    }

    @Test
    void definition_isComplete() {
        GetDevicesByTypeTool tool = new GetDevicesByTypeTool(mapper);
        ToolDefinition def = tool.getDefinition();
        assertEquals("get_devices_by_type", def.getCode());
        assertEquals(ToolType.QUERY, def.getType());
        assertTrue(def.getInputSchema().contains("deviceType"));
    }

    @Test
    void execute_returnsAllDevicesOfType() {
        when(mapper.selectList(any())).thenReturn(List.of(
                device("CHILLER-001", "CHILLER", "RUNNING", 78.5),
                device("CHILLER-002", "CHILLER", "STOPPED", 0)
        ));
        GetDevicesByTypeTool tool = new GetDevicesByTypeTool(mapper);

        ToolResult result = tool.execute(Map.of("deviceType", "CHILLER"));

        assertEquals(ToolResultStatus.SUCCESS, result.getStatus());
        List<?> list = (List<?>) result.getResult();
        assertEquals(2, list.size());
        Map<?, ?> first = (Map<?, ?>) list.get(0);
        assertEquals("CHILLER-001", first.get("deviceId"));
        assertEquals("RUNNING", first.get("status"));
    }

    @Test
    void execute_unknownTypeReturnsEmptyList() {
        when(mapper.selectList(any())).thenReturn(List.of());
        GetDevicesByTypeTool tool = new GetDevicesByTypeTool(mapper);

        ToolResult result = tool.execute(Map.of("deviceType", "BOILER"));

        assertEquals(ToolResultStatus.SUCCESS, result.getStatus());
        assertTrue(((List<?>) result.getResult()).isEmpty());
    }

    @Test
    void execute_missingTypeReturnsFailed() {
        GetDevicesByTypeTool tool = new GetDevicesByTypeTool(mapper);
        ToolResult result = tool.execute(Map.of());
        assertEquals(ToolResultStatus.FAILED, result.getStatus());
    }
}
