package com.example.miniaagent.llm;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * LLM 配置启动期校验
 * <p>
 * 规则 Planner 已移除，缺少 base-url 时每次执行都会失败；
 * 校验必须在启动期就拦住，并且错误信息要能指出该配哪个环境变量。
 */
class LlmPropertiesTest {

    @Test
    void enabledWithoutBaseUrl_failsFast() {
        LlmProperties properties = new LlmProperties();
        properties.setEnabled(true);

        IllegalStateException error = assertThrows(IllegalStateException.class, properties::validate);
        assertTrue(error.getMessage().contains("LLM_BASE_URL"), "错误信息应指出缺失的变量名");
    }

    @Test
    void enabledWithBaseUrl_passes() {
        LlmProperties properties = new LlmProperties();
        properties.setEnabled(true);
        properties.setBaseUrl("http://localhost:11434/v1");

        assertDoesNotThrow(properties::validate);
    }

    @Test
    void disabledWithoutBaseUrl_passes() {
        LlmProperties properties = new LlmProperties();
        properties.setEnabled(false);

        assertDoesNotThrow(properties::validate);
    }
}
