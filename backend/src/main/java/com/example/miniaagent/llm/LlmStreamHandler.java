package com.example.miniaagent.llm;

/**
 * 流式响应回调
 * <p>
 * 逐片接收模型输出。实现方（作答节点）在 {@link #onContent} 里同时做两件事：
 * 累积全文、把增量推给前端。
 */
public interface LlmStreamHandler {

    /**
     * 收到一段增量文本
     * <p>
     * 可能为空串（某些端点在角色帧、结束帧里带 `content: ""`），调用方应忽略空串。
     *
     * @param delta 增量文本
     */
    void onContent(String delta);

    /**
     * 收到用量信息
     * <p>
     * 多数端点只在最后一个 chunk 给出；Ollama 的 OpenAI 兼容端点不返回 usage，
     * 此时该方法不会被调用，统计侧保持 null 而不是 0。
     *
     * @param usage 用量
     */
    default void onUsage(LlmUsage usage) {
    }

    /**
     * 收到模型名（部分端点在每个 chunk 都带）
     *
     * @param model 模型名
     */
    default void onModel(String model) {
    }

    /**
     * 是否已取消
     * <p>
     * 读取循环每行检查一次，返回 true 时立即停止并关闭连接，
     * 避免为一个已经关掉的页面继续烧 token。
     *
     * @return true 表示应停止读取
     */
    default boolean isCancelled() {
        return false;
    }
}
