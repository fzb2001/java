package com.example.miniaagent.llm;

/**
 * LLM 调用异常
 * <p>
 * 统一包装网络超时、HTTP 错误、响应格式异常等，供上层决定是否回退。
 */
public class LlmException extends RuntimeException {

    public LlmException(String message) {
        super(message);
    }

    public LlmException(String message, Throwable cause) {
        super(message, cause);
    }
}
