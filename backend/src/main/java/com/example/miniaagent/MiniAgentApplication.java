package com.example.miniaagent;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Mini Agent Runtime 启动类
 * <p>
 * Spring Boot 应用入口，负责启动整个后端服务。
 */
@SpringBootApplication
@MapperScan({
        "com.example.miniaagent.agent.infrastructure.mapper",
        "com.example.miniaagent.memory.infrastructure.mapper",
        "com.example.miniaagent.trace.infrastructure.mapper",
        "com.example.miniaagent.user.infrastructure.mapper"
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
