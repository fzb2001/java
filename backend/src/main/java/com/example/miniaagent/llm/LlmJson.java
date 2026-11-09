package com.example.miniaagent.llm;

/**
 * LLM 输出 JSON 提取工具
 * <p>
 * 模型经常在 JSON 外包裹 markdown 代码块或说明文字，这里统一容错。
 */
public final class LlmJson {

    private LlmJson() {
    }

    /**
     * 从模型输出中提取第一个 JSON 对象
     *
     * @param raw 模型原始输出
     * @return JSON 文本
     * @throws IllegalArgumentException 输出为空或找不到 JSON
     */
    public static String extractObject(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("LLM 返回内容为空");
        }

        String text = raw.trim();
        if (text.startsWith("```")) {
            int firstNewline = text.indexOf('\n');
            if (firstNewline > 0) {
                text = text.substring(firstNewline + 1);
            }
            int fence = text.lastIndexOf("```");
            if (fence >= 0) {
                text = text.substring(0, fence);
            }
            text = text.trim();
        }

        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start < 0 || end <= start) {
            throw new IllegalArgumentException("未找到 JSON 对象");
        }
        return text.substring(start, end + 1);
    }
}
