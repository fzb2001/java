package com.example.miniaagent.agent.domain;

import com.example.miniaagent.common.enums.State;
import com.example.miniaagent.planner.model.ExecutionPlan;
import lombok.Data;

import java.util.HashMap;
import java.util.Map;

/**
 * Agent 运行时上下文
 * <p>
 * 用于存储 Agent 执行过程中的会话信息和状态数据。
 * 是所有模块之间唯一的通信方式。
 * <p>
 * 符合 AP-010: AgentContext 是唯一共享上下文
 * 符合 AP-011: AgentContext 不负责业务
 * 符合 AP-012: Context 是模块之间唯一通信方式
 */
@Data
public class AgentContext {

    /**
     * 会话 ID，用于标识唯一的对话会话
     */
    private String conversationId;

    /**
     * 用户输入内容
     */
    private String userInput;

    /**
     * 变量映射，用于存储会话过程中的动态变量
     */
    private Map<String, Object> variables;

    /**
     * 执行状态，取值参考 {@link State} 枚举
     */
    private State state;

    /**
     * 执行计划，由 Planner 生成
     */
    private ExecutionPlan executionPlan;

    /**
     * 获取变量值
     *
     * @param key 变量名
     * @return 变量值，如果不存在则返回 null
     */
    public Object getVariable(String key) {
        if (variables == null) {
            return null;
        }
        return variables.get(key);
    }

    /**
     * 设置变量值
     *
     * @param key   变量名
     * @param value 变量值
     */
    public void setVariable(String key, Object value) {
        if (variables == null) {
            variables = new HashMap<>();
        }
        variables.put(key, value);
    }

    /**
     * 获取变量值（带默认值）
     *
     * @param key          变量名
     * @param defaultValue 默认值
     * @return 变量值，如果不存在则返回默认值
     */
    public Object getVariable(String key, Object defaultValue) {
        if (variables == null) {
            return defaultValue;
        }
        return variables.getOrDefault(key, defaultValue);
    }

    /**
     * 判断变量是否存在
     *
     * @param key 变量名
     * @return 是否存在
     */
    public boolean hasVariable(String key) {
        return variables != null && variables.containsKey(key);
    }
}