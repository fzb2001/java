package com.example.miniaagent.runtime.api.config;

import com.example.miniaagent.common.concurrent.MdcTaskDecorator;
import com.example.miniaagent.runtime.api.stream.SseStreamSink;
import com.example.miniaagent.runtime.api.stream.StreamSinkFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

/**
 * 流式执行的线程池配置
 * <p>
 * 同步接口跑在 Tomcat 请求线程上，一次请求占满整个执行周期；流式必须把执行挪到独立线程，
 * 否则「一边执行一边推事件」无处落脚。
 */
@Configuration
@EnableConfigurationProperties(RuntimeStreamProperties.class)
public class RuntimeStreamConfig {

    public static final String STREAM_EXECUTOR = "agentStreamExecutor";

    /**
     * 执行线程池
     * <p>
     * 拒绝策略选 AbortPolicy 而不是 CallerRunsPolicy：
     * 后者会把任务退回 Tomcat 线程执行，等于把「不占用请求线程」的改造收益完全抹掉，
     * 而且会让容器线程阻塞几十秒。队列满时由控制器回一个 busy 事件更诚实。
     */
    @Bean(name = STREAM_EXECUTOR)
    public ThreadPoolTaskExecutor agentStreamExecutor(RuntimeStreamProperties properties) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(properties.getCorePoolSize());
        executor.setMaxPoolSize(properties.getMaxPoolSize());
        executor.setQueueCapacity(properties.getQueueCapacity());
        executor.setThreadNamePrefix("agent-stream-");
        executor.setTaskDecorator(new MdcTaskDecorator());
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        // 不设 daemon：优雅停机时让正在输出的流有机会收尾
        executor.setDaemon(false);
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        executor.initialize();
        return executor;
    }

    /**
     * 事件出口工厂：把 SseEmitter 包装成可写事件的 sink
     */
    @Bean
    public StreamSinkFactory streamSinkFactory(ObjectMapper objectMapper, RuntimeStreamProperties properties) {
        return emitter -> new SseStreamSink(emitter, objectMapper, properties);
    }
}
