package com.example.miniaagent.memory;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Summary 模块配置
 * <p>
 * 绑定 {@code memory.summary.*} 配置项：
 * <pre>
 * memory:
 *   summary:
 *     enabled: true
 *     trigger-rounds: 10
 * </pre>
 */
@Data
@Component
@ConfigurationProperties(prefix = "memory.summary")
public class SummaryProperties {

    /** 是否启用自动摘要 */
    private boolean enabled = true;

    /**
     * 触发轮数：累计新增多少"轮"对话后触发一次 Summary。
     * 1 轮 = User Message + Assistant Message。
     * 默认 10 轮触发一次。
     */
    private int triggerRounds = 10;
}
