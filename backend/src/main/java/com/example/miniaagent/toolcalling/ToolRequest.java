package com.example.miniaagent.toolcalling;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * Tool 请求：LLM 要求系统执行的一次 Tool 调用
 * <p>
 * 只表达"要调用谁、传什么参数"，不关心具体如何执行。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ToolRequest {

    /** 工具唯一标识（ToolDefinition.code） */
    private String toolCode;

    /** 实际参数 */
    private Map<String, Object> arguments;
}
