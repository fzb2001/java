package com.example.miniaagent.runtime.api.controller;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.agent.service.AgentAccessGuard;
import com.example.miniaagent.auth.UserContext;
import com.example.miniaagent.common.enums.State;
import com.example.miniaagent.memory.service.ConversationAccessGuard;
import com.example.miniaagent.runtime.api.config.RuntimeStreamConfig;
import com.example.miniaagent.runtime.api.config.RuntimeStreamProperties;
import com.example.miniaagent.runtime.api.dto.RuntimeExecuteRequest;
import com.example.miniaagent.runtime.api.stream.RuntimeStreamRunner;
import com.example.miniaagent.runtime.api.stream.StreamSink;
import com.example.miniaagent.runtime.api.stream.StreamSinkFactory;
import com.example.miniaagent.runtime.core.AgentRuntime;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

/**
 * Runtime 流式控制器
 * <p>
 * 与 {@link RuntimeController} 走同一条执行链（同一个 AgentRuntime、同一套节点），
 * 区别只在于「结果怎么送到客户端」：这里把执行放到独立线程，过程中把计划、步骤进度、
 * 作答增量通过 SSE 推出去，最后发 done 或 error。
 * <p>
 * 为什么单独一个控制器而不是给 /execute 加参数：
 * <ul>
 *   <li>同步接口是既有 API 契约与测试的锚点，替换风险不值当</li>
 *   <li>流式需要额外的构造依赖（线程池），塞进原控制器会把它的 5 个测试一起改坏</li>
 * </ul>
 * 客户端注意：{@code EventSource} 只支持 GET，这里必须用 fetch + ReadableStream 读响应体。
 */
@Slf4j
@RestController
@RequestMapping("/api/runtime")
public class RuntimeStreamController {

    private final AgentAccessGuard accessGuard;
    private final ConversationAccessGuard conversationGuard;
    private final RuntimeStreamRunner runner;
    private final RuntimeStreamProperties streamProperties;
    private final StreamSinkFactory sinkFactory;
    private final Executor executor;

    public RuntimeStreamController(AgentAccessGuard accessGuard,
                                   ConversationAccessGuard conversationGuard,
                                   AgentRuntime agentRuntime,
                                   ObjectMapper objectMapper,
                                   RuntimeStreamProperties streamProperties,
                                   StreamSinkFactory sinkFactory,
                                   @Qualifier(RuntimeStreamConfig.STREAM_EXECUTOR) Executor executor) {
        this.accessGuard = accessGuard;
        this.conversationGuard = conversationGuard;
        this.runner = new RuntimeStreamRunner(agentRuntime, objectMapper);
        this.streamProperties = streamProperties;
        this.sinkFactory = sinkFactory;
        this.executor = executor;
    }

    /**
     * 流式执行 Agent
     *
     * @param request  执行请求
     * @param response 用于设置反缓冲响应头
     * @return SSE 连接
     */
    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@Valid @RequestBody RuntimeExecuteRequest request, HttpServletResponse response) {
        log.info("Received stream request: agentId={}, conversationId={}",
                request.getAgentId(), request.getConversationId());

        Agent agent = accessGuard.requireUsable(request.getAgentId());
        conversationGuard.requireAccessible(request.getConversationId());

        // 中间层（nginx / 网关）默认会缓冲响应体，会把「逐字」攒成一整块发出来
        response.setHeader("Cache-Control", "no-cache, no-transform");
        response.setHeader("X-Accel-Buffering", "no");

        AgentContext context = buildContext(request, agent);
        SseEmitter emitter = new SseEmitter(streamProperties.getTimeoutMs());
        StreamSink sink = sinkFactory.create(emitter);
        context.setProgressListener(sink);

        // 立即回一个 start，让客户端尽早拿到响应头，不必等第一次模型调用
        Map<String, Object> start = new LinkedHashMap<>();
        start.put("v", 1);
        start.put("traceId", context.getTraceId());
        start.put("conversationId", context.getConversationId());
        start.put("agentId", context.getAgentId());
        start.put("startTime", System.currentTimeMillis());
        sink.event("start", start);

        MDC.put("traceId", context.getTraceId());
        try {
            executor.execute(() -> runner.run(agent, context, sink));
        } catch (RejectedExecutionException e) {
            log.warn("流式执行被拒绝，队列已满: traceId={}", context.getTraceId());
            sink.event("error", busyPayload(context));
            sink.complete();
        } finally {
            MDC.remove("traceId");
        }

        return emitter;
    }

    private Map<String, Object> busyPayload(AgentContext context) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("code", "BUSY");
        payload.put("message", "执行队列已满，请稍后重试");
        payload.put("traceId", context.getTraceId());
        return payload;
    }

    private AgentContext buildContext(RuntimeExecuteRequest request, Agent agent) {
        AgentContext context = new AgentContext();
        context.setConversationId(request.getConversationId());
        context.setUserInput(request.getUserInput());
        context.setVariables(request.getVariables());
        context.setState(State.CREATED);
        context.setAgentId(agent.getId());
        context.setUserId(UserContext.requireUserId());
        context.setTraceId(UUID.randomUUID().toString());
        context.setSource(request.getSource() != null ? request.getSource() : "WEB");
        return context;
    }
}
