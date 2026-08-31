package com.example.miniaagent.agent.domain;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * RuntimeData 单元测试
 * <p>
 * 覆盖：get / put / containsKey / getByPath（JsonPath 语义）。
 */
class RuntimeDataTest {

    @Test
    void putAndGet_roundTrip() {
        RuntimeData runtimeData = new RuntimeData();
        runtimeData.put("serverMetric", 95);

        assertEquals(95, runtimeData.get("serverMetric"));
        assertTrue(runtimeData.containsKey("serverMetric"));
        assertFalse(runtimeData.isEmpty());
        assertEquals(1, runtimeData.size());
    }

    @Test
    void get_missingKey_returnsNullOrDefault() {
        RuntimeData runtimeData = new RuntimeData();

        assertNull(runtimeData.get("missing"));
        assertEquals("default", runtimeData.get("missing", "default"));
    }

    @Test
    void getByPath_supportsDollarPrefix() {
        RuntimeData runtimeData = new RuntimeData();
        Map<String, Object> cpuResult = new HashMap<>();
        cpuResult.put("cpu", 95);
        runtimeData.put("cpuResult", cpuResult);

        // "$.cpuResult" -> cpuResult
        assertEquals(cpuResult, runtimeData.getByPath("$.cpuResult"));
        // 无 $ 前缀同样生效
        assertEquals(cpuResult, runtimeData.getByPath("cpuResult"));
        // 不存在返回 null
        assertNull(runtimeData.getByPath("$.missing"));
    }

    @Test
    void getAll_returnsCopy() {
        RuntimeData runtimeData = new RuntimeData();
        runtimeData.put("key", "value");

        Map<String, Object> all = runtimeData.getAll();
        all.put("extra", "mutated");

        // 修改副本不影响原数据
        assertFalse(runtimeData.containsKey("extra"));
        assertEquals(1, runtimeData.size());
    }

    @Test
    void clear_removesAll() {
        RuntimeData runtimeData = new RuntimeData();
        runtimeData.put("a", 1);
        runtimeData.clear();

        assertTrue(runtimeData.isEmpty());
    }
}
