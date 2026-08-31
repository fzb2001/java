package com.example.miniaagent.agent.domain;

import java.util.HashMap;
import java.util.Map;

/**
 * Runtime 运行数据
 * <p>
 * 负责保存执行过程中的业务数据，用于 PlanStep 之间的数据传递。
 * <p>
 * RuntimeData 保存的是：执行数据（如 serverMetric、analysisResult）。
 * 不是：执行记录（执行记录由 ExecutionHistory 负责）。
 * <p>
 * 符合 AP-017: RuntimeData 负责步骤间数据流转
 * 符合 AP-018: RuntimeData 与 ExecutionHistory 分离
 */
public class RuntimeData {

    private final Map<String, Object> data = new HashMap<>();

    /**
     * 获取数据
     *
     * @param key 数据键
     * @return 数据值，如果不存在则返回 null
     */
    public Object get(String key) {
        return data.get(key);
    }

    /**
     * 获取数据（带默认值）
     *
     * @param key          数据键
     * @param defaultValue 默认值
     * @return 数据值，如果不存在则返回默认值
     */
    public Object get(String key, Object defaultValue) {
        return data.getOrDefault(key, defaultValue);
    }

    /**
     * 设置数据
     *
     * @param key   数据键
     * @param value 数据值
     */
    public void put(String key, Object value) {
        data.put(key, value);
    }

    /**
     * 判断数据是否存在
     *
     * @param key 数据键
     * @return 是否存在
     */
    public boolean containsKey(String key) {
        return data.containsKey(key);
    }

    /**
     * 根据 JsonPath 获取数据
     *
     * @param jsonPath JsonPath 表达式，如 "$.cpuResult"
     * @return 数据值
     */
    public Object getByPath(String jsonPath) {
        if (jsonPath == null || jsonPath.isEmpty()) {
            return null;
        }
        String normalizedPath = jsonPath.startsWith("$") ? jsonPath.substring(1) : jsonPath;
        if (normalizedPath.startsWith(".")) {
            normalizedPath = normalizedPath.substring(1);
        }
        return data.get(normalizedPath);
    }

    /**
     * 获取所有数据
     *
     * @return 数据 Map
     */
    public Map<String, Object> getAll() {
        return new HashMap<>(data);
    }

    /**
     * 清空数据
     */
    public void clear() {
        data.clear();
    }

    /**
     * 获取数据大小
     *
     * @return 数据条目数
     */
    public int size() {
        return data.size();
    }

    /**
     * 判断是否为空
     *
     * @return 是否为空
     */
    public boolean isEmpty() {
        return data.isEmpty();
    }
}