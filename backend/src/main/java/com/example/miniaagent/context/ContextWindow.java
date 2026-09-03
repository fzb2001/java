package com.example.miniaagent.context;

/**
 * ContextWindow 接口
 * <p>
 * 只负责构建一次 LLM 调用所需的上下文：
 * 获取会话信息 / 摘要 / 最近 N 条历史消息，按规定顺序组织并返回结果。
 * <p>
 * 不负责持久化、创建会话、更新 Summary、调用 LLM、Token 计算等。
 */
public interface ContextWindow {

    /**
     * 构建上下文
     *
     * @param request 输入（conversationId / systemPrompt / currentUserInput）
     * @return 按顺序组织的上下文结果
     */
    ContextWindowResult build(ContextWindowRequest request);
}
