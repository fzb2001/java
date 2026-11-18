package com.example.miniaagent.llm;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

/**
 * LLM 自动配置
 * <p>
 * 只装配一个 {@link LlmClient} Bean；具体启用与否由 {@link LlmProperties#isEnabled()}
 * 在运行期判断，避免"有配置没 Key"导致启动失败。
 */
@Configuration
@EnableConfigurationProperties(LlmProperties.class)
public class LlmConfig {

    /**
     * 创建 OpenAI 兼容客户端
     *
     * @param properties    LLM 配置
     * @param objectMapper  JSON 解析器
     * @return LLM 客户端
     */
    @Bean
    public LlmClient llmClient(LlmProperties properties, ObjectMapper objectMapper) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(properties.getTimeoutMs());
        requestFactory.setReadTimeout(properties.getTimeoutMs());

        // base-url 为空时给一个不可达占位地址，避免 RestClient 构建失败；
        // 运行期 isAvailable() 会拦截该情况并直接失败（规则 Planner 已移除，没有兜底）。
        String baseUrl = StringUtils.hasText(properties.getBaseUrl())
                ? properties.getBaseUrl()
                : "http://localhost:1";

        RestClient restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .build();

        return new OpenAiCompatibleClient(restClient, properties, objectMapper);
    }
}
