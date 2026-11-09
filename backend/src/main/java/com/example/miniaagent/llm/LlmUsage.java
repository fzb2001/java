package com.example.miniaagent.llm;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Token 使用量
 * <p>
 * 对应 OpenAI usage 字段，用于成本统计与 RuntimeResult 预留字段回填。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LlmUsage {

    private Integer promptTokens;

    private Integer completionTokens;

    private Integer totalTokens;
}
