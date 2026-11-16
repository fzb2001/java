package com.example.miniaagent.runtime.api.stream;

import com.example.miniaagent.planner.model.ExecutionPlan;
import com.example.miniaagent.planner.model.PlanStep;
import com.example.miniaagent.runtime.api.config.RuntimeStreamProperties;
import com.example.miniaagent.runtime.progress.ExecutionProgressListener;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 把执行进度写到 SSE 连接
 * <p>
 * 同时实现两个角色：
 * <ul>
 *   <li>{@link StreamSink}：控制器用它发 start/done/error 这类「传输层自己知道的事件」</li>
 *   <li>{@link ExecutionProgressListener}：执行链用它发 plan/step/answer 这类「执行过程中的事件」</li>
 * </ul>
 * <p>
 * 三条硬约束：
 * 1. 任何 send 失败都只标记关闭，**绝不向上抛**——客户端断开是正常操作，
 *    冒泡上去会被 Pipeline 当成执行失败，把 plan 标成 FAILED
 * 2. 作答增量按时间/字符合批：小模型逐 token 输出会打出几百个 TCP 小包
 * 3. 只有控制器线程发 start，之后全部由执行线程发，不并发写
 */
@Slf4j
public class SseStreamSink implements StreamSink {

    private final SseEmitter emitter;
    private final ObjectMapper objectMapper;
    private final RuntimeStreamProperties properties;

    private final AtomicBoolean closed = new AtomicBoolean(false);
    private final AtomicBoolean completed = new AtomicBoolean(false);

    private final StringBuilder pendingAnswer = new StringBuilder();
    private long lastFlushAt = System.currentTimeMillis();

    private volatile boolean answerStarted;
    private volatile boolean answerTruncated;

    public SseStreamSink(SseEmitter emitter, ObjectMapper objectMapper, RuntimeStreamProperties properties) {
        this.emitter = emitter;
        this.objectMapper = objectMapper;
        this.properties = properties;

        // 客户端断开 / 超时 / 出错：都只影响「还要不要继续推」，不影响执行本身
        emitter.onCompletion(this::markClosed);
        emitter.onTimeout(() -> {
            log.debug("SSE 连接超时，停止推送");
            markClosed();
        });
        emitter.onError(e -> {
            log.debug("SSE 连接异常，停止推送: {}", e.getMessage());
            markClosed();
        });
    }

    // ================= StreamSink =================

    @Override
    public void event(String name, Object payload) {
        if (!isOpen()) {
            return;
        }
        try {
            SseEmitter.SseEventBuilder builder = SseEmitter.event().name(name);
            if (payload == null) {
                builder.data("{}", MediaType.APPLICATION_JSON);
            } else {
                builder.data(payload, MediaType.APPLICATION_JSON);
            }
            emitter.send(builder);
        } catch (Exception e) {
            log.debug("SSE 事件发送失败，标记连接关闭: event={}, error={}", name, e.getMessage());
            markClosed();
        }
    }

    @Override
    public boolean isOpen() {
        return !closed.get() && !completed.get();
    }

    @Override
    public void complete() {
        flushAnswer();
        if (completed.compareAndSet(false, true)) {
            try {
                emitter.complete();
            } catch (Exception e) {
                log.debug("关闭 SSE 连接失败: {}", e.getMessage());
            }
        }
    }

    @Override
    public boolean isAnswerStarted() {
        return answerStarted;
    }

    @Override
    public boolean isAnswerTruncated() {
        return answerTruncated;
    }

    // ================= ExecutionProgressListener =================

    @Override
    public boolean streamsAnswer() {
        return true;
    }

    @Override
    public boolean isCancelled() {
        return !isOpen();
    }

    @Override
    public void onPlanReady(ExecutionPlan plan) {
        if (plan == null) {
            return;
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("planId", plan.getPlanId());
        payload.put("name", plan.getName());
        payload.put("goal", plan.getGoal());
        payload.put("steps", describeSteps(plan));
        event("plan", payload);
    }

    @Override
    public void onStepStarted(PlanStep step, int index, int total) {
        event("step", stepPayload(step, "RUNNING", index, total, null, null));
    }

    @Override
    public void onStepFinished(PlanStep step, boolean success, long durationMs) {
        event("step", stepPayload(step, success ? "SUCCESS" : "FAILED", -1, -1, durationMs,
                step == null ? null : step.getErrorMessage()));
    }

    @Override
    public synchronized void onAnswerDelta(String delta) {
        if (delta == null || delta.isEmpty() || !isOpen()) {
            return;
        }
        pendingAnswer.append(delta);
        long now = System.currentTimeMillis();
        boolean due = now - lastFlushAt >= properties.getAnswerFlushIntervalMs()
                || pendingAnswer.length() >= properties.getAnswerFlushChars();
        if (due) {
            flushAnswer();
        }
    }

    @Override
    public synchronized void onAnswerFinished(String fullText, boolean truncated) {
        flushAnswer();
        answerTruncated = truncated;
    }

    /**
     * 把攒着的增量发出去
     */
    private synchronized void flushAnswer() {
        if (pendingAnswer.length() == 0) {
            return;
        }
        String text = pendingAnswer.toString();
        pendingAnswer.setLength(0);
        lastFlushAt = System.currentTimeMillis();
        answerStarted = true;
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("delta", text);
        event("answer", payload);
    }

    private void markClosed() {
        closed.set(true);
    }

    private List<Map<String, Object>> describeSteps(ExecutionPlan plan) {
        List<Map<String, Object>> steps = new ArrayList<>();
        if (plan.getSteps() == null) {
            return steps;
        }
        for (PlanStep step : plan.getSteps()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("stepId", step.getStepId());
            item.put("name", step.getName());
            item.put("action", step.getAction());
            item.put("status", step.getStatus() == null ? null : step.getStatus().name());
            // 刻意不带 result：工具数据只喂给模型，不向前端回显
            steps.add(item);
        }
        return steps;
    }

    private Map<String, Object> stepPayload(PlanStep step, String status, int index, int total,
                                           Long durationMs, String errorMessage) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("stepId", step == null ? null : step.getStepId());
        payload.put("name", step == null ? null : step.getName());
        payload.put("action", step == null ? null : step.getAction());
        payload.put("status", status);
        if (index >= 0) {
            payload.put("index", index);
        }
        if (total >= 0) {
            payload.put("total", total);
        }
        if (durationMs != null) {
            payload.put("durationMs", durationMs);
        }
        if (errorMessage != null) {
            payload.put("errorMessage", errorMessage);
        }
        return payload;
    }
}
