package com.example.miniaagent.toolcalling;

import com.example.miniaagent.device.Device;
import com.example.miniaagent.device.infrastructure.mapper.DeviceMapper;
import com.example.miniaagent.toolcalling.builtin.GetDeviceStatusTool;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * GetDeviceStatusTool 单元测试（Mock DeviceMapper）
 */
class GetDeviceStatusToolTest {

    private DeviceMapper mapper = mock(DeviceMapper.class);

    private Device device(String id, String status, double load) {
        Device d = new Device();
        d.setDeviceId(id);
        d.setDeviceName(id + "名称");
        d.setDeviceType("CHILLER");
        d.setLocation("3F机房");
        d.setStatus(status);
        d.setLoadRate(BigDecimal.valueOf(load));
        return d;
    }

    @Test
    void definition_isComplete() {
        GetDeviceStatusTool tool = new GetDeviceStatusTool(mapper);
        ToolDefinition def = tool.getDefinition();
        assertEquals("get_device_status", def.getCode());
        assertEquals(ToolType.QUERY, def.getType());
        assertTrue(def.getDescription().contains("设备"));
        assertTrue(def.getInputSchema().contains("deviceId"));
    }

    @Test
    void execute_knownDeviceReturnsStatus() {
        when(mapper.selectOne(any())).thenReturn(device("CHILLER-001", "RUNNING", 78.5));
        GetDeviceStatusTool tool = new GetDeviceStatusTool(mapper);

        ToolResult result = tool.execute(Map.of("deviceId", "CHILLER-001"));
        assertEquals(ToolResultStatus.SUCCESS, result.getStatus());
        Map<?, ?> data = (Map<?, ?>) result.getResult();
        assertEquals("RUNNING", data.get("status"));
        assertEquals(new BigDecimal("78.5"), data.get("load"));
    }

    @Test
    void execute_unknownDeviceReturnsFailed() {
        when(mapper.selectOne(any())).thenReturn(null);
        GetDeviceStatusTool tool = new GetDeviceStatusTool(mapper);

        ToolResult result = tool.execute(Map.of("deviceId", "CHILLER-999"));
        assertEquals(ToolResultStatus.FAILED, result.getStatus());
        assertTrue(String.valueOf(result.getResult()).contains("not found"));
    }

    @Test
    void execute_missingDeviceIdReturnsFailed() {
        GetDeviceStatusTool tool = new GetDeviceStatusTool(mapper);

        ToolResult result = tool.execute(Map.of());
        assertEquals(ToolResultStatus.FAILED, result.getStatus());
    }
}
