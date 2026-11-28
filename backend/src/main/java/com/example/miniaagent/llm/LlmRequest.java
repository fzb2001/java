package com.example.miniaagent.llm;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * LLM 请求
 * <p>
 * 与具体厂商解耦：只描述一次对话补全所需的通用参数，
 * 由 {@link LlmClient} 的实现负责转换成各厂商协议。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LlmRequest {

    /**
     * 模型名称；为空时使用配置中的默认模型
     */
    private String model;

    /**
     * 对话消息列表（system / user / assistant / tool）
     */
    private List<LlmMessage> messages;

    /**
     * 可用工具声明（OpenAI tools 数组格式）
     * <p>
     * 为空时退化为纯对话请求，行为与引入工具循环之前完全一致。
     */
    private List<Map<String, Object>> tools;

    /**
     * 采样温度
     */
    private Double temperature;

    /**
     * 最大生成 token 数
     */
    private Integer maxTokens;

    /**
     * 是否要求返回 JSON 对象（部分兼容端点支持 response_format）
     * <p>
     * 与 {@link #tools} 互斥使用：JSON 模式用于「让模型吐结构化计划」，
     * 工具模式由模型自己决定输出形态。
     */
    private boolean jsonMode;
}
