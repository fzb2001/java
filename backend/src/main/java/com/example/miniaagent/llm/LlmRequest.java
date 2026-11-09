package com.example.miniaagent.llm;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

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
     * 对话消息列表（system / user / assistant）
     */
    private List<LlmMessage> messages;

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
     */
    private boolean jsonMode;
}
