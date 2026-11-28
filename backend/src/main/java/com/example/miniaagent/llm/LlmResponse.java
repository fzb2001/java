package com.example.miniaagent.llm;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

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

    /**
     * 模型请求的工具调用；为空表示模型本轮直接作答（即认为任务收尾）
     * <p>
     * 循环执行器据此判断「继续调工具」还是「结束」——这是模型自行收尾的判据，
     * 不依赖任何本地状态或轮次猜测。
     */
    private List<LlmToolCall> toolCalls;
}
