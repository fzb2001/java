package com.example.miniaagent.toolcalling;

import com.example.miniaagent.device.Device;
import com.example.miniaagent.device.infrastructure.mapper.DeviceMapper;
import com.example.miniaagent.toolcalling.builtin.GetDeviceStatusTool;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * DefaultToolExecutor 单元测试
 */
class DefaultToolExecutorTest {

    private DefaultToolExecutor executor;

    @BeforeEach
    void setUp() {
        DeviceMapper mapper = mock(DeviceMapper.class);
        Device chiller = new Device();
        chiller.setDeviceId("CHILLER-001");
        chiller.setStatus("RUNNING");
        chiller.setLoadRate(BigDecimal.valueOf(78.5));
        when(mapper.selectOne(any())).thenReturn(chiller);

        DefaultToolRegistry registry = new DefaultToolRegistry();
        registry.register(new GetDeviceStatusTool(mapper));
        executor = new DefaultToolExecutor(registry);
    }

    @Test
    void execute_success() {
        ToolResult result = executor.execute(new ToolRequest("get_device_status", Map.of("deviceId", "CHILLER-001")));

        assertEquals(ToolResultStatus.SUCCESS, result.getStatus());
        Map<?, ?> data = (Map<?, ?>) result.getResult();
        assertEquals("CHILLER-001", data.get("deviceId"));
        assertEquals("RUNNING", data.get("status"));
    }

    @Test
    void execute_toolNotFoundReturnsFailed() {
        ToolResult result = executor.execute(new ToolRequest("unknown_tool", Map.of()));

        assertEquals(ToolResultStatus.FAILED, result.getStatus());
        assertTrue(String.valueOf(result.getResult()).contains("not found"));
    }

    @Test
    void execute_emptyToolCodeReturnsFailed() {
        ToolResult result = executor.execute(new ToolRequest(null, Map.of()));

        assertEquals(ToolResultStatus.FAILED, result.getStatus());
    }

    @Test
    void execute_missingParameterReturnsFailed() {
        ToolResult result = executor.execute(new ToolRequest("get_device_status", Map.of()));

        assertEquals(ToolResultStatus.FAILED, result.getStatus());
        assertTrue(String.valueOf(result.getResult()).contains("deviceId"));
    }
}
