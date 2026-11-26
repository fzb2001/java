package com.example.miniaagent.agent.domain;

import com.example.miniaagent.common.enums.State;
import com.example.miniaagent.llm.LlmCallStats;
import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.runtime.core.lifecycle.LifecycleStage;
import com.example.miniaagent.runtime.progress.ExecutionProgressListener;
import lombok.Data;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Agent 运行时上下文
 * <p>
 * AgentContext 是一次 Agent 执行过程中的共享状态空间。
 * 它负责保存当前任务执行状态、ExecutionPlan、Runtime运行数据、Tool执行记录、系统元数据。
 * <p>
 * AgentContext ≠ ConversationContext。
 * ConversationContext 负责历史交流，AgentContext 负责当前任务执行。
 * <p>
 * 结构：
 * AgentContext
 * ├── ExecutionContext（执行上下文）
 * │
 * ├── RuntimeData（运行数据）
 * │
 * ├── ExecutionHistory（执行历史）
 * │
 * └── Metadata（元数据）
 * <p>
 * 符合 AP-007: AgentContext 是运行状态空间
 * 符合 AP-008: 一个 AgentContext 对应一个 ExecutionPlan
 * 符合 AP-012: Context 负责数据共享，Event 负责状态通知
 * 符合 AP-019: AgentContext 不是长期存储
 */
@Data
public class AgentContext {

    /**
     * 会话 ID，用于标识唯一的对话会话
     */
    private String conversationId;

    /**
     * 协作链 ID
     * <p>
     * 多 Agent 串行协作时由编排层注入，同一链上的每个 Agent 各自持有独立的 Context，
     * 但共享这个 ID，使多条 trace 可以被串起来查看。
     */
    private String chainId;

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
     * 生命周期阶段，取值参考 {@link LifecycleStage} 枚举
     * <p>
     * 阶段状态属于本次执行的状态空间（AP-007），随 AgentContext 逐请求隔离，
     * 不允许存放在单例组件中（并发请求会互相覆盖）。
     */
    private LifecycleStage lifecycleStage = LifecycleStage.INITIALIZED;

    /**
     * 执行计划，由 Planner 生成
     */
    private ExecutionPlan executionPlan;

    /**
     * 运行数据，负责保存执行过程中的业务数据，用于 PlanStep 之间的数据传递
     */
    private RuntimeData runtimeData;

    /**
     * 执行历史，负责记录 Agent 执行轨迹，用于 Reflection、Debug、Monitoring、Trace
     */
    private ExecutionHistory executionHistory;

    /**
     * Agent ID
     */
    private Long agentId;

    /**
     * 用户 ID，用于权限校验和个性化
     */
    private String userId;

    /**
     * 追踪 ID，用于全链路日志追踪
     */
    private String traceId;

    /**
     * 调用来源，如 "WEB" / "API" / "CRON"
     */
    private String source;

    /**
     * 本次执行可见的历史窗口（由 MemoryLoadNode 填充，供 Planner 组装提示词）
     * <p>
     * 注意：这不是「会话存储」，只是执行期的只读快照；
     * 会话事实存放在 chat_message 表，由 Memory 模块负责读写。
     */
    private List<ConversationTurn> conversationHistory = new ArrayList<>();

    /**
     * 执行进度旁路监听器（由传输层注入，默认空实现）
     * <p>
     * 只有流式接口会设置它；同步接口与单测保持默认值，执行链行为完全不变。
     * 它不是业务数据，不参与任何决策，只往外播报「进行到哪一步、生成了哪些字」。
     */
    private ExecutionProgressListener progressListener = ExecutionProgressListener.NOOP;

    /**
     * LLM 调用统计（懒创建，供 Planner / ToolSelector / Responder 累计 token 与模型名）
     */
    private LlmCallStats llmCallStats;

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

    /**
     * 获取 RuntimeData，如果不存在则创建
     *
     * @return RuntimeData 实例
     */
    public RuntimeData getRuntimeData() {
        if (runtimeData == null) {
            runtimeData = new RuntimeData();
        }
        return runtimeData;
    }

    /**
     * 获取 ExecutionHistory，如果不存在则创建
     *
     * @return ExecutionHistory 实例
     */
    public ExecutionHistory getExecutionHistory() {
        if (executionHistory == null) {
            executionHistory = new ExecutionHistory();
        }
        return executionHistory;
    }

    /**
     * 获取进度监听器，null 时回落空实现
     * <p>
     * 手写此方法是为了做 null 兜底：即使某处显式 set 了 null，调用方也不会 NPE。
     * Lombok 检测到同名方法后会跳过生成。
     *
     * @return 永不返回 null
     */
    public ExecutionProgressListener getProgressListener() {
        return progressListener == null ? ExecutionProgressListener.NOOP : progressListener;
    }

    /**
     * 获取 LLM 调用统计，不存在则创建
     *
     * @return LlmCallStats 实例
     */
    public LlmCallStats getLlmCallStats() {
        if (llmCallStats == null) {
            llmCallStats = new LlmCallStats();
        }
        return llmCallStats;
    }
}