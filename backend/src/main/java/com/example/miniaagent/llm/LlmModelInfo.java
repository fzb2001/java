package com.example.miniaagent.llm;

/**
 * 模型信息（用于前端模型选择器展示）
 */
public record LlmModelInfo(String name, String label, String model) {

    public static LlmModelInfo of(LlmProperties.LlmModel m) {
        return new LlmModelInfo(m.getName(), m.displayName(), m.getModel());
    }
}
