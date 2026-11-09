package com.example.miniaagent.llm;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * LLM 响应
 * <p>
 * 统一封装文本内容、实际模型、结束原因与 token 使用量。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LlmResponse {

    /**
     * 模型返回的文本内容
     */
    private String content;

    /**
     * 实际使用的模型名称
     */
    private String model;

    /**
     * 结束原因，如 stop / length
     */
    private String finishReason;

    /**
     * token 使用量
     */
    private LlmUsage usage;
}
