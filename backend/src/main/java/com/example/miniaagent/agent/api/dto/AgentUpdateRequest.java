package com.example.miniaagent.agent.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 更新 Agent 请求对象
 * <p>
 * PUT 为全量更新语义，名称同样必填；id 由路径参数提供，不从请求体接收。
 */
@Data
public class AgentUpdateRequest {

    /**
     * Agent 名称，不能为空
     */
    @NotBlank(message = "Agent 名称不能为空")
    @Size(max = 100, message = "Agent 名称长度不能超过 100")
    private String name;

    /**
     * Agent 描述信息
     */
    private String description;

    /**
     * 系统提示词
     */
    private String systemPrompt;
}
