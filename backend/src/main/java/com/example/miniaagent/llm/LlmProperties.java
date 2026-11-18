package com.example.miniaagent.llm;

import jakarta.annotation.PostConstruct;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.StringUtils;

/**
 * LLM 配置
 * <p>
 * 通过 {@code app.llm.*} 配置，敏感信息（api-key）只从环境变量读取，不入库。
 * 未启用或未配置 base-url 时，规划会直接失败（规则 Planner 已移除，没有兜底）。
 */
@Data
@ConfigurationProperties(prefix = "app.llm")
public class LlmProperties {

    /**
     * 是否启用 LLM（默认关闭，配置 Key 后显式开启）
     */
    private boolean enabled = false;

    /**
     * OpenAI 兼容端点，例如 http://host:port/v1
     */
    private String baseUrl;

    /**
     * API Key，建议通过环境变量 LLM_API_KEY 注入
     */
    private String apiKey;

    /**
     * 默认模型
     */
    private String model = "deepseek-flash";

    /**
     * 采样温度（作答用）
     */
    private double temperature = 0.2D;

    /**
     * 规划采样温度
     * <p>
     * 固定 0：规划本质是「要不要工具 / 排几步」的分类判断，采样带来的随机性只会让结果抖动。
     * 实测 1.5B 在 0.2 下同一句「你能做什么」会时而空计划、时而三步，降到 0 后完全稳定。
     */
    private double planTemperature = 0.0D;

    /**
     * 最大生成 token 数
     */
    private int maxTokens = 1024;

    /**
     * 连接 / 读取超时（毫秒）
     */
    private int timeoutMs = 30000;

    /**
     * 是否请求 JSON 输出模式（端点不支持时保持 false）
     */
    private boolean jsonMode = false;

    /**
     * 规划最大尝试次数（含首次）
     * <p>
     * 只在「模型输出了内容但不符合契约」时重试（带错误反馈），
     * 传输层错误（超时 / 401 / 5xx）不重试——那类问题重试只会让等待翻倍。
     * 设为 1 表示不重试。
     * <p>
     * 替代了原来的 {@code allow-fallback}：规则 Planner 已移除，没有「回退」这个选项了。
     */
    private int planMaxAttempts = 2;

    /**
     * 是否启用流式作答
     * <p>
     * 只对流式接口生效：同步接口 /execute 始终走阻塞调用，
     * 关闭后流式接口会退化为「一次性返回完整回答」，行为仍可用。
     */
    private boolean streamEnabled = true;

    /**
     * 是否请求 {@code stream_options.include_usage}
     * <p>
     * OpenAI / DeepSeek 支持；Ollama 的 OpenAI 兼容端点不返回 usage，
     * 个别网关对未知字段会直接 400，因此做成开关。
     */
    private boolean streamIncludeUsage = true;

    /**
     * 是否启用 LLM 工具选择（关闭后工具选择全部走规则）
     */
    private boolean toolSelectionEnabled = true;

    /**
     * 是否允许模型「思考」再回答
     * <p>
     * 只对推理型端点有意义（智谱 GLM-4.x 通过 {@code thinking} 字段控制）。
     * 关闭时会在请求体里显式发送 {@code "thinking":{"type":"disabled"}}；
     * 开启（默认）时<b>不发送任何字段</b>，因此对不支持该参数的端点零影响。
     * <p>
     * <b>为什么要能关</b>：规划是一个分类判断，不需要长链推理；实测 glm-4.7 在开启思考时
     * 会先把 token 预算耗尽在 {@code reasoning_content} 上，返回的 {@code content} 为空，
     * 客户端只读 content，于是整轮规划被判成失败。
     */
    private boolean thinkingEnabled = true;

    /**
     * 是否启用作答节点（关闭后 RuntimeResult.data 仍是最后一步工具的输出）
     */
    private boolean answerEnabled = true;

    /**
     * 拼进提示词的历史对话字符预算（超出时丢弃最旧的消息；<=0 表示不带历史）
     * <p>
     * Memory 窗口按条数截断，这里按字符数再兜一层：
     * 一条报告可能几百字，10 条历史足以把小模型的上下文挤满并拖慢推理。
     */
    private int historyMaxChars = 1200;

    /**
     * 启用 LLM 时必须给出可用端点
     * <p>
     * 规则 Planner 已移除、没有兜底，缺 base-url 时每次执行都会失败。
     * 与其等第一次请求才报错，不如启动时直接拒绝启动，并指出缺哪个环境变量。
     */
    @PostConstruct
    void validate() {
        if (enabled && !StringUtils.hasText(baseUrl)) {
            throw new IllegalStateException(
                    "app.llm.enabled=true 但 base-url 为空：请设置环境变量 LLM_BASE_URL，"
                            + "或显式设置 LLM_ENABLED=false 关闭 LLM（关闭后规划会直接失败）");
        }
    }
}
