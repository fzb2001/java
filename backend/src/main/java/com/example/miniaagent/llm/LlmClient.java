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
     * 发起一次流式对话补全
     * <p>
     * 声明为 default 方法有两个原因：
     * <ul>
     *   <li>不破坏已有实现（测试里的 FakeLlmClient 只实现 chat 也能编译）</li>
     *   <li>提供明确的降级语义：不支持流式的实现直接抛 LlmException，
     *       由调用方决定「回退阻塞调用」还是「报错」，而不是悄悄返回半截内容</li>
     * </ul>
     * 返回值是**聚合后**的完整响应（content 为全部增量拼接），
     * 便于调用方与 {@link #chat} 用同一套逻辑处理。
     *
     * @param request 请求参数
     * @param handler 增量回调
     * @return 聚合后的响应
     * @throws LlmException 不支持流式，或调用失败
     */
    default LlmResponse streamChat(LlmRequest request, LlmStreamHandler handler) {
        throw new LlmException("provider " + provider() + " 不支持流式输出");
    }

    /**
     * 供应商标识，用于日志与排查
     *
     * @return 供应商标识
     */
    default String provider() {
        return "openai-compatible";
    }
}
