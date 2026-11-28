package com.example.miniaagent.loop;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * 循环执行器自动配置
 * <p>
 * 只做一件事：把 {@link AgentLoopProperties} 纳入 Spring 配置体系。
 * 执行器本身用 {@code @Component} 声明，没有额外 Bean 需要装配。
 */
@Configuration
@EnableConfigurationProperties(AgentLoopProperties.class)
public class AgentLoopConfig {
}
