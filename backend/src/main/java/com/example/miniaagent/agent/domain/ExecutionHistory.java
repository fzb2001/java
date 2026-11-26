package com.example.miniaagent.agent.domain;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 执行历史记录
 * <p>
 * 负责记录 Agent 执行轨迹，用于 Reflection、Debug、Monitoring、Trace。
 * <p>
 * ExecutionHistory 保存的是：执行过程记录（如调用SNMP、耗时200ms、成功）。
 * 不是：业务数据（业务数据由 RuntimeData 负责）。
 * <p>
 * 符合 AP-018: RuntimeData 与 ExecutionHistory 分离
 * 符合 AP-037: ExecutionHistory 是系统记忆来源之一
 */
public class ExecutionHistory {

    private final List<HistoryEntry> entries = new ArrayList<>();

    /**
     * 添加执行记录
     *
     * @param entry 执行记录条目
     */
    public void addEntry(HistoryEntry entry) {
        entries.add(entry);
    }

    /**
     * 添加执行记录（简化方法）
     *
     * @param stepId   步骤 ID
     * @param action   执行的动作
     * @param toolName 使用的工具名称
     * @param input    输入参数
     * @param output   输出结果
     * @param success  是否成功
     * @param errorMsg 错误信息（失败时）
     * @param duration 耗时（毫秒）
     */
    public HistoryEntry addEntry(String stepId, String action, String toolName, Object input, Object output,
                                 boolean success, String errorMsg, long duration) {
        return addEntry(stepId, action, toolName, input, output, success, errorMsg, duration, null, null);
    }

    /**
     * 添加执行记录（带工具选择信息）
     * <p>
     * 记录"为什么选这个工具"，供 Trace / Reflection / 前端展示使用。
     *
     * @param stepId          步骤 ID
     * @param action          执行的动作
     * @param toolName        使用的工具名称
     * @param input           输入参数
     * @param output          输出结果
     * @param success         是否成功
     * @param errorMsg        错误信息（失败时）
     * @param duration        耗时（毫秒）
     * @param selectionReason 工具选择理由
     * @param selectionSource 工具选择来源（single / rule / llm / fallback）
     * @return 新建的记录条目，调用方可继续填充 reflection / retryCount
     */
    public HistoryEntry addEntry(String stepId, String action, String toolName, Object input, Object output,
                                 boolean success, String errorMsg, long duration,
                                 String selectionReason, String selectionSource) {
        HistoryEntry entry = new HistoryEntry();
        entry.setStepId(stepId);
        entry.setAction(action);
        entry.setToolName(toolName);
        entry.setInput(input);
        entry.setOutput(output);
        entry.setSuccess(success);
        entry.setErrorMessage(errorMsg);
        entry.setDuration(duration);
        entry.setSelectionReason(selectionReason);
        entry.setSelectionSource(selectionSource);
        entry.setTimestamp(LocalDateTime.now());
        entries.add(entry);
        return entry;
    }

    /**
     * 获取所有执行记录
     *
     * @return 执行记录列表
     */
    public List<HistoryEntry> getEntries() {
        return new ArrayList<>(entries);
    }

    /**
     * 获取记录数量
     *
     * @return 记录数量
     */
    public int size() {
        return entries.size();
    }

    /**
     * 判断是否为空
     *
     * @return 是否为空
     */
    public boolean isEmpty() {
        return entries.isEmpty();
    }

    /**
     * 获取最后一条记录
     *
     * @return 最后一条记录，如果为空则返回 null
     */
    public HistoryEntry getLastEntry() {
        if (entries.isEmpty()) {
            return null;
        }
        return entries.get(entries.size() - 1);
    }

    /**
     * 执行记录条目
     */
    @Data
    public static class HistoryEntry {

        /**
         * 步骤 ID
         */
        private String stepId;

        /**
         * 执行的动作（能力标识）
         */
        private String action;

        /**
         * 使用的工具名称
         */
        private String toolName;

        /**
         * 输入参数
         */
        private Object input;

        /**
         * 输出结果
         */
        private Object output;

        /**
         * 是否成功
         */
        private boolean success;

        /**
         * 错误信息（失败时）
         */
        private String errorMessage;

        /**
         * 耗时（毫秒）
         */
        private long duration;

        /**
         * 时间戳
         */
        private LocalDateTime timestamp;

        /**
         * 工具选择理由
         */
        private String selectionReason;

        /**
         * 工具选择来源：single / rule / llm / fallback
         */
        private String selectionSource;

        /**
         * Reflection 结论，形如 "RETRY: 连接超时，可能是瞬时抖动"
         * <p>
         * 只在被反思过的失败尝试上非空，供轨迹回放与事后评估反思质量。
         */
        private String reflection;

        /**
         * 该步骤的重试次数（0 表示首次执行）
         */
        private Integer retryCount;
    }
}