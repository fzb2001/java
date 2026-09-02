package com.example.miniaagent.llm;

import java.util.List;
import java.util.function.Consumer;

/**
 * LLM 客户端接口
 * <p>
 * 抽象大语言模型的对话调用能力，支持多模型（多供应商），
 * 当前实现为 OpenAI 兼容协议（OpenAiLlmClient），未来可扩展其它协议实现。
 */
public interface LlmClient {

    /**
     * 是否已配置至少一个可用模型
     *
     * @return true=可调用
     */
    boolean isConfigured();

    /**
     * 列出当前可用（已配置）的模型，供前端模型选择器使用
     *
     * @return 可用模型信息列表
     */
    List<LlmModelInfo> listModels();

    /**
     * 当前默认模型的模型名称（未配置时返回空字符串）
     *
     * @return 模型名称
     */
    String getModelName();

    /**
     * 非流式对话（使用默认模型）
     *
     * @param messages 消息列表
     * @return 模型回复文本
     */
    String chat(List<LlmMessage> messages);

    /**
     * 非流式对话（指定模型）
     *
     * @param modelName 模型标识（models 中的 name），为空使用默认模型
     * @param messages  消息列表
     * @return 模型回复文本
     */
    String chat(String modelName, List<LlmMessage> messages);

    /**
     * 流式对话（使用默认模型），按片段实时回调
     *
     * @param messages 消息列表
     * @param onChunk  每个内容片段回调
     */
    void stream(List<LlmMessage> messages, Consumer<String> onChunk);

    /**
     * 流式对话（指定模型），按片段实时回调
     *
     * @param modelName 模型标识，为空使用默认模型
     * @param messages  消息列表
     * @param onChunk   每个内容片段回调
     */
    void stream(String modelName, List<LlmMessage> messages, Consumer<String> onChunk);

    /**
     * 便捷方法：非流式单轮对话（默认模型）
     *
     * @param systemPrompt 系统提示词（可为空）
     * @param userInput    用户输入
     * @return 模型回复文本
     */
    default String chat(String systemPrompt, String userInput) {
        return chat((String) null, systemPrompt, userInput);
    }

    /**
     * 便捷方法：非流式单轮对话（指定模型）
     *
     * @param modelName    模型标识，为空使用默认模型
     * @param systemPrompt 系统提示词（可为空）
     * @param userInput    用户输入
     * @return 模型回复文本
     */
    default String chat(String modelName, String systemPrompt, String userInput) {
        java.util.List<LlmMessage> messages = new java.util.ArrayList<>();
        if (systemPrompt != null && !systemPrompt.isBlank()) {
            messages.add(LlmMessage.system(systemPrompt));
        }
        messages.add(LlmMessage.user(userInput));
        return chat(modelName, messages);
    }

    /**
     * 便捷方法：流式单轮对话（默认模型）
     *
     * @param systemPrompt 系统提示词（可为空）
     * @param userInput    用户输入
     * @param onChunk      每个内容片段回调
     */
    default void stream(String systemPrompt, String userInput, Consumer<String> onChunk) {
        stream((String) null, systemPrompt, userInput, onChunk);
    }

    /**
     * 便捷方法：流式单轮对话（指定模型）
     *
     * @param modelName    模型标识，为空使用默认模型
     * @param systemPrompt 系统提示词（可为空）
     * @param userInput    用户输入
     * @param onChunk      每个内容片段回调
     */
    default void stream(String modelName, String systemPrompt, String userInput, Consumer<String> onChunk) {
        java.util.List<LlmMessage> messages = new java.util.ArrayList<>();
        if (systemPrompt != null && !systemPrompt.isBlank()) {
            messages.add(LlmMessage.system(systemPrompt));
        }
        messages.add(LlmMessage.user(userInput));
        stream(modelName, messages, onChunk);
    }
}
