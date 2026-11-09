package com.example.miniaagent.llm;

/**
 * LLM 客户端接口
 * <p>
 * 平台与具体模型厂商之间的唯一契约。所有实现（OpenAI 兼容、本地 Ollama、
 * 未来其它厂商适配器）都遵循同一接口，上层 Planner 不感知厂商差异。
 */
public interface LlmClient {

    /**
     * 发起一次对话补全
     *
     * @param request 请求参数
     * @return 模型响应
     * @throws LlmException 调用失败（网络、鉴权、限流、响应格式异常等）
     */
    LlmResponse chat(LlmRequest request);

    /**
     * 供应商标识，用于日志与排查
     *
     * @return 供应商标识
     */
    default String provider() {
        return "openai-compatible";
    }
}
