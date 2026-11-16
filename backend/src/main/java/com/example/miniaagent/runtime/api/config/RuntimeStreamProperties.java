package com.example.miniaagent.runtime.api.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 流式执行配置（{@code app.runtime.stream.*}）
 * <p>
 * 与 LLM 配置分开：这里管的是「传输与线程」，LLM 配置管的是「模型调用」。
 */
@Data
@ConfigurationProperties(prefix = "app.runtime.stream")
public class RuntimeStreamProperties {

    /**
     * SseEmitter 超时（毫秒）。0 表示永不超时，生产不建议。
     * <p>
     * 默认 180000 与前端 fetch 的超时对齐：规划 30s + 工具毫秒级 + 流式作答几十秒。
     */
    private long timeoutMs = 180_000L;

    /**
     * 执行线程池核心线程数
     */
    private int corePoolSize = 4;

    /**
     * 执行线程池最大线程数
     */
    private int maxPoolSize = 16;

    /**
     * 执行线程池队列容量；满了直接拒绝并回 busy 事件，不走 CallerRunsPolicy
     * （后者会退回 Tomcat 线程执行长任务，等于把改造收益抹掉）
     */
    private int queueCapacity = 64;

    /**
     * 作答增量合批间隔（毫秒）。小模型逐 token 输出会打出几百个 TCP 小包，
     * 合批到 40ms 对「逐字」观感没有影响，但能把帧数压到约 1/10。
     */
    private long answerFlushIntervalMs = 40L;

    /**
     * 作答增量合批的字符阈值：攒够这么多字符立即发送，避免慢模型下长时间没反馈
     */
    private int answerFlushChars = 64;
}
