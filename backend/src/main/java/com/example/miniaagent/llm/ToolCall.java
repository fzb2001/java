package com.example.miniaagent.llm;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * LLM 返回的一次 Tool Call 请求
 * <p>
 * 表示 LLM 要求系统调用某个工具。
 * arguments 第一版保留原始 JSON 字符串，后续再转换为 Map。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ToolCall {

    /** Tool Call ID（用于关联 tool 结果消息） */
    private String id;

    /** 工具标识（对应 ToolDefinition.code / LLM 的 function name） */
    private String toolCode;

    /** 参数 JSON 字符串 */
    private String arguments;
}
