package com.example.miniaagent.llm;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 一次执行内的 LLM 调用统计
 * <p>
 * 一次执行可能调用模型多次：LlmPlanner 规划、LlmToolSelector 选工具（候选唯一时短路不调）、
 * ResponderNode 作答。三处都往这里累计，最后由 {@code DefaultAgentRuntime} 回填到
 * {@code RuntimeResult.tokenUsage / modelName}。
 * <p>
 * 注意：部分端点（如 Ollama 的 OpenAI 兼容端点）不返回 usage，此时相关字段保持 null，
 * 不做「猜一个 token 数」的填充——宁可为空，也不要给前端一个假数字。
 */
public class LlmCallStats {

    private final AtomicInteger calls = new AtomicInteger();
    private final AtomicLong promptTokens = new AtomicLong();
    private final AtomicLong completionTokens = new AtomicLong();
    private final AtomicLong totalTokens = new AtomicLong();
    private volatile String lastModel;
    private volatile LlmUsage lastUsage;

    /**
     * 记录一次调用
     *
     * @param response 模型响应，允许为 null（调用失败但走了降级路径时）
     */
    public void record(LlmResponse response) {
        if (response == null) {
            return;
        }
        calls.incrementAndGet();
        if (response.getModel() != null && !response.getModel().isBlank()) {
            lastModel = response.getModel();
        }
        LlmUsage usage = response.getUsage();
        if (usage != null) {
            lastUsage = usage;
            // LlmUsage 的字段是包装类型，端点可能只给 total 或干脆缺项，不能直接拆箱
            promptTokens.addAndGet(intOrZero(usage.getPromptTokens()));
            completionTokens.addAndGet(intOrZero(usage.getCompletionTokens()));
            totalTokens.addAndGet(intOrZero(usage.getTotalTokens()));
        }
    }

    private int intOrZero(Integer value) {
        return value == null ? 0 : value;
    }

    /**
     * @return 累计调用次数
     */
    public int callCount() {
        return calls.get();
    }

    /**
     * @return 累计总 token；一次 usage 都没拿到时返回 null（而不是 0）
     */
    public Long totalTokensOrNull() {
        return lastUsage == null ? null : totalTokens.get();
    }

    /**
     * @return 累计提示词 token；无数据返回 null
     */
    public Long promptTokensOrNull() {
        return lastUsage == null ? null : promptTokens.get();
    }

    /**
     * @return 累计生成 token；无数据返回 null
     */
    public Long completionTokensOrNull() {
        return lastUsage == null ? null : completionTokens.get();
    }

    /**
     * @return 最后一个非空模型名；从未成功调用返回 null
     */
    public String modelNameOrNull() {
        return lastModel;
    }

    /**
     * @return 最后一次拿到的 usage，供 SSE done 事件展示明细；无数据返回 null
     */
    public LlmUsage lastUsage() {
        return lastUsage;
    }
}
