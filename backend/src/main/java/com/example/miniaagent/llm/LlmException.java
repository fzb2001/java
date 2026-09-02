package com.example.miniaagent.llm;

/**
 * LLM 调用异常
 * <p>
 * 封装大模型调用过程中的错误（网络异常、鉴权失败、协议错误、响应解析失败等）。
 */
public class LlmException extends RuntimeException {

    public LlmException(String message) {
        super(message);
    }

    public LlmException(String message, Throwable cause) {
        super(message, cause);
    }
}
