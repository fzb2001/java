package com.example.miniaagent.context;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * ContextWindow 配置
 * <p>
 * 绑定 {@code context.*} 配置项：
 * <pre>
 * context:
 *   max-history-messages: 20
 * </pre>
 */
@Data
@Component
@ConfigurationProperties(prefix = "context")
public class ContextProperties {

    /** 注入 LLM 的最大历史消息条数（默认 20），数据库直接 LIMIT 限制 */
    private int maxHistoryMessages = 20;
}
