package com.example.miniaagent;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration;

/**
 * Mini Agent Runtime 启动类
 * <p>
 * Spring Boot 应用入口，负责启动整个后端服务。
 * 排除 Redis 自动配置，Redis 暂时只引入依赖不使用。
 */
@SpringBootApplication(exclude = {RedisAutoConfiguration.class})
@MapperScan({
        "com.example.miniaagent.agent.infrastructure.mapper",
        "com.example.miniaagent.system.infrastructure.mapper",
        "com.example.miniaagent.memory.infrastructure.mapper",
        "com.example.miniaagent.device.infrastructure.mapper"
})
public class MiniAgentApplication {

    /**
     * 应用主入口方法
     *
     * @param args 命令行参数
     */
    public static void main(String[] args) {
        SpringApplication.run(MiniAgentApplication.class, args);
    }
}