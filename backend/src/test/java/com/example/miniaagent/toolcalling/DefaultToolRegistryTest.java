package com.example.miniaagent.toolcalling;

import com.example.miniaagent.device.infrastructure.mapper.DeviceMapper;
import com.example.miniaagent.toolcalling.builtin.GetDeviceStatusTool;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/**
 * DefaultToolRegistry 单元测试
 */
class DefaultToolRegistryTest {

    private DefaultToolRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new DefaultToolRegistry();
    }

    @Test
    void register_addsToolAndDefinition() {
        GetDeviceStatusTool tool = new GetDeviceStatusTool(mock(DeviceMapper.class));
        registry.register(tool);

        assertNotNull(registry.getTool("get_device_status"));
        assertEquals("Get Device Status", registry.getDefinition("get_device_status").getName());
        assertEquals(1, registry.getDefinitions().size());
    }

    @Test
    void register_duplicateCodeThrows() {
        registry.register(new GetDeviceStatusTool(mock(DeviceMapper.class)));
        assertThrows(IllegalStateException.class, () -> registry.register(new GetDeviceStatusTool(mock(DeviceMapper.class))));
    }

    @Test
    void getTool_unknownReturnsNull() {
        assertNull(registry.getTool("no_such_tool"));
    }

    @Test
    void remove_deletesToolAndDefinition() {
        registry.register(new GetDeviceStatusTool(mock(DeviceMapper.class)));
        registry.remove("get_device_status");

        assertNull(registry.getTool("get_device_status"));
        assertTrue(registry.getDefinitions().isEmpty());
    }

    @Test
    void getDefinitions_returnsAllRegistered() {
        registry.register(new GetDeviceStatusTool(mock(DeviceMapper.class)));
        List<ToolDefinition> defs = registry.getDefinitions();
        assertEquals(1, defs.size());
        assertEquals("get_device_status", defs.get(0).getCode());
        assertEquals(ToolType.QUERY, defs.get(0).getType());
    }
}
