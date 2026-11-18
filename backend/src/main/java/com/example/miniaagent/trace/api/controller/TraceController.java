package com.example.miniaagent.trace.api.controller;

import com.example.miniaagent.common.exception.BusinessException;
import com.example.miniaagent.common.response.R;
import com.example.miniaagent.trace.api.vo.TraceDetailVO;
import com.example.miniaagent.trace.api.vo.TraceSummaryVO;
import com.example.miniaagent.trace.domain.TraceDetail;
import com.example.miniaagent.trace.service.TraceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 执行轨迹查询接口
 * <p>
 * 与 {@code /api/conversations/{id}/messages} 的分工：消息接口返回「结论」，
 * 本接口返回「过程」——每一步用了哪个工具、为什么选它、耗时多久、入参出参是什么。
 */
@Slf4j
@RestController
@RequestMapping("/api/traces")
@RequiredArgsConstructor
public class TraceController {

    private final TraceService traceService;

    /**
     * 查询单条执行轨迹
     *
     * @param traceId 执行链路 ID（来自 SSE done 事件或消息的 traceId 字段）
     * @return 轨迹详情；不存在返回 404
     */
    @GetMapping("/{traceId}")
    public R<TraceDetailVO> get(@PathVariable String traceId) {
        log.info("查询执行轨迹: traceId={}", traceId);
        return traceService.find(traceId)
                .map(TraceDetailVO::from)
                .map(R::success)
                .orElseThrow(() -> new BusinessException(404, "执行轨迹不存在: " + traceId));
    }

    /**
     * 按会话查询最近的轨迹列表
     *
     * @param conversationId 会话 ID
     * @param limit          最多返回条数，默认 20、上限 200
     * @return 轨迹摘要列表
     */
    @GetMapping
    public R<List<TraceSummaryVO>> list(@RequestParam String conversationId,
                                        @RequestParam(defaultValue = "20") int limit) {
        if (!StringUtils.hasText(conversationId)) {
            throw new BusinessException(400, "conversationId 不能为空");
        }
        log.info("查询会话轨迹列表: conversationId={}, limit={}", conversationId, limit);
        List<TraceSummaryVO> traces = traceService.listByConversation(conversationId, limit)
                .stream()
                .map(TraceSummaryVO::from)
                .toList();
        return R.success(traces);
    }
}
