package com.example.miniaagent.agent.api.vo;

import com.example.miniaagent.agent.domain.Agent;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * Agent 返回对象
 * <p>
 * 只暴露客户端需要的字段，避免实体直出泄露 {@code @TableName} 等持久化细节。
 */
@Data
public class AgentVO {

    /**
     * 主键 ID
     */
    private Long id;

    /**
     * Agent 名称
     */
    private String name;

    /**
     * Agent 描述信息
     */
    private String description;

    /**
     * 系统提示词
     */
    private String systemPrompt;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

    /**
     * 更新时间
     */
    private LocalDateTime updateTime;

    /**
     * 由领域对象转换为返回对象
     *
     * @param agent 领域对象
     * @return 返回对象；入参为 null 时返回 null
     */
    public static AgentVO from(Agent agent) {
        if (agent == null) {
            return null;
        }
        AgentVO vo = new AgentVO();
        vo.setId(agent.getId());
        vo.setName(agent.getName());
        vo.setDescription(agent.getDescription());
        vo.setSystemPrompt(agent.getSystemPrompt());
        vo.setCreateTime(agent.getCreateTime());
        vo.setUpdateTime(agent.getUpdateTime());
        return vo;
    }
}
