package com.example.miniaagent.toolcalling;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Tool 能力描述
 * <p>
 * 负责描述"工具叫什么、干什么、需要什么参数"，是 LLM 唯一能看到的 Tool 形态。
 * 与真正执行的 {@link Tool} 分离。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ToolDefinition {

    /** 工具唯一标识（全局唯一，如 get_device_status），用于 ToolRegistry 定位 */
    private String code;

    /** 工具展示名称（人类阅读，如 Get Device Status） */
    private String name;

    /** 能力描述（告诉 LLM 什么时候应该使用我，非常重要） */
    private String description;

    /** 业务分类（V1 仅语义标签） */
    private ToolType type;

    /** 输入参数 JSON Schema 字符串 */
    private String inputSchema;
}
