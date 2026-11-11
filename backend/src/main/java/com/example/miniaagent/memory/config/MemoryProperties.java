package com.example.miniaagent.memory.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Memory 配置
 * <p>
 * 窗口策略只做截断、不做摘要：本地 1.5B 模型上下文有限，
 * 摘要需要额外的模型调用，留到后续里程碑。
 */
@Data
@ConfigurationProperties(prefix = "app.memory")
public class MemoryProperties {

    /**
     * 注入 Planner 的历史消息条数（最近 N 条）
     */
    private int windowSize = 10;

    /**
     * 会话标题最大长度（取首条用户消息截断）
     */
    private int titleMaxLength = 30;
}
