package com.example.miniaagent.llm;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * LLM 配置属性
 * <p>
 * 绑定 {@code mini-agent.llm.*} 配置项，支持多模型（多供应商）列表。
 * 每个模型可独立配置 base-url / api-key / model，api-key 推荐通过环境变量注入。
 * <p>
 * 示例（application.yml）：
 * <pre>
 * mini-agent:
 *   llm:
 *     default-model: qwen3.8-flash
 *     timeout-seconds: 60
 *     models:
 *       - name: qwen3.8-flash
 *         label: 通义千问 Flash
 *         base-url: https://xxx/compatible-mode/v1
 *         api-key: ${DASHSCOPE_API_KEY:}
 *         model: qwen3.8-flash
 *       - name: glm-4.5-air
 *         label: 智谱 GLM-4.5-Air
 *         base-url: https://open.bigmodel.cn/api/paas/v4/
 *         api-key: ${BIGMODEL_API_KEY:}
 *         model: GLM-4.5-Air
 * </pre>
 */
@Data
@Component
@ConfigurationProperties(prefix = "mini-agent.llm")
public class LlmProperties {

    /** 默认模型（对应 models 中的 name），为空时取第一个已配置模型 */
    private String defaultModel = "";

    /** 请求超时时间（秒） */
    private long timeoutSeconds = 60;

    /** 模型列表 */
    private List<LlmModel> models = new ArrayList<>();

    /**
     * 单个模型配置
     */
    @Data
    public static class LlmModel {
        /** 唯一标识（前端选择器使用） */
        private String name;
        /** 展示名称 */
        private String label = "";
        /** 兼容 OpenAI Chat Completions 协议的服务地址 */
        private String baseUrl = "";
        /** API Key */
        private String apiKey = "";
        /** 实际请求使用的模型名 */
        private String model = "";
        /** 采样温度 */
        private Double temperature = 0.7;

        public String displayName() {
            return label != null && !label.isBlank() ? label : name;
        }
    }

    /**
     * 已配置可用（具备 baseUrl + apiKey + model）的模型列表
     *
     * @return 可用模型列表
     */
    public List<LlmModel> getConfiguredModels() {
        return models.stream()
                .filter(m -> notBlank(m.getBaseUrl())
                        && notBlank(m.getApiKey())
                        && notBlank(m.getModel()))
                .toList();
    }

    /**
     * 是否已配置至少一个可用模型
     *
     * @return true=可用
     */
    public boolean isConfigured() {
        return !getConfiguredModels().isEmpty();
    }

    /**
     * 解析模型配置：优先按 name 匹配，其次默认模型，最后第一个可用模型
     *
     * @param name 模型标识（可为空）
     * @return 模型配置；无可用模型时返回 null
     */
    public LlmModel resolve(String name) {
        if (notBlank(name)) {
            for (LlmModel m : models) {
                if (name.equals(m.getName())) {
                    return m;
                }
            }
        }
        if (notBlank(defaultModel)) {
            for (LlmModel m : models) {
                if (defaultModel.equals(m.getName())) {
                    return m;
                }
            }
        }
        return models.isEmpty() ? null : models.get(0);
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
