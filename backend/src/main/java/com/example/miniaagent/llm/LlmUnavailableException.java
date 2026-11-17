package com.example.miniaagent.llm;

/**
 * 模型不可用（未启用或未配置端点）
 * <p>
 * 与 {@link LlmException} 的区别在于<b>可重试性</b>：
 * 这个异常表示「环境没准备好」，重试一百次也一样失败；
 * 而 {@link LlmException} 可能来自一次偶发的网络抖动或不合契约的输出。
 * <p>
 * 单独成类是为了让调用方能一眼分辨「该去配 Key」还是「该重试」，
 * 也便于将来在接口层映射成不同的 HTTP 状态。
 */
public class LlmUnavailableException extends LlmException {

    public LlmUnavailableException(String message) {
        super(message);
    }
}
