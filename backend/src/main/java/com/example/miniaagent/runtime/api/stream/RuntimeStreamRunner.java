package com.example.miniaagent.runtime.api.stream;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import com.example.miniaagent.runtime.core.AgentRuntime;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 流式执行的实际执行体
 * <p>
 * 从控制器里抽出来的唯一理由是可测：控制器还要构造 {@code SseEmitter}、写响应头、提交线程池，
 * 这些都不适合在单测里断言；而「跑完发 done 还是 error」才是真正需要固定下来的语义。
 * 抽出后这里只依赖 {@link StreamSink} 接口，测试注入假实现即可。
 */
@Slf4j
@RequiredArgsConstructor
public class RuntimeStreamRunner {

    private final AgentRuntime agentRuntime;
    private final ObjectMapper objectMapper;

    /**
     * 跑完整链路，并按结果发送 done 或 error（两者互斥）
     *
     * @param agent   当前 Agent
     * @param context 执行上下文（已注入监听器）
     * @param sink    事件出口
     */
    public void run(Agent agent, AgentContext context, StreamSink sink) {
        try {
            RuntimeResult result = agentRuntime.execute(agent, context);
            String answer = asText(result.getData());

            if (Boolean.FALSE.equals(result.getSuccess())) {
                sink.event("error", errorPayload(context, "EXECUTION_FAILED",
                        StringUtils.hasText(result.getErrorMessage()) ? result.getErrorMessage() : "执行失败"));
            } else if (!StringUtils.hasText(answer)) {
                // 作答一条增量都没有：不拿报告模板顶包，明确告诉前端「回答没生成出来」
                sink.event("error", errorPayload(context, "ANSWER_EMPTY", "回答生成失败，请重试"));
            } else {
                sink.event("done", donePayload(result, answer, sink.isAnswerTruncated()));
            }
        } catch (Throwable t) {
            log.error("流式执行异常: traceId={}", context.getTraceId(), t);
            sink.event("error", errorPayload(context, "INTERNAL",
                    t.getMessage() != null ? t.getMessage() : "服务器内部错误"));
        } finally {
            sink.complete();
        }
    }

    private Map<String, Object> donePayload(RuntimeResult result, String answer, boolean truncated) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("success", true);
        payload.put("traceId", result.getTraceId());
        payload.put("conversationId", result.getConversationId());
        payload.put("duration", result.getDuration());
        payload.put("planStatus", result.getPlan() == null || result.getPlan().getStatus() == null
                ? null : result.getPlan().getStatus().name());
        // 完整回答：客户端即使漏收某个 answer 帧，也能用它兜底校正
        payload.put("data", answer);
        payload.put("modelName", result.getModelName());
        payload.put("tokenUsage", result.getTokenUsage());
        payload.put("toolCalls", result.getToolCalls());
        payload.put("truncated", truncated);
        // 带上完整计划（含各步结果）供调试与后续 Trace 使用；前端不渲染
        payload.put("plan", result.getPlan());
        return payload;
    }

    private Map<String, Object> errorPayload(AgentContext context, String code, String message) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("code", code);
        payload.put("message", message);
        payload.put("traceId", context.getTraceId());
        return payload;
    }

    /**
     * 把 data 归一成字符串：回答总是字符串；工具原始产物（对象）序列化后兜底
     */
    private String asText(Object data) {
        if (data == null) {
            return "";
        }
        if (data instanceof String text) {
            return text;
        }
        try {
            return objectMapper.writeValueAsString(data);
        } catch (Exception e) {
            return String.valueOf(data);
        }
    }
}
