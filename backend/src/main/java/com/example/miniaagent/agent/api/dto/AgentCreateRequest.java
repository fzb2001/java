package com.example.miniaagent.agent.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 创建 Agent 请求对象
 * <p>
 * 只接收客户端可写的字段，避免客户端直接绑定实体（含 id / 持久化表映射）。
 */
@Data
public class AgentCreateRequest {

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
