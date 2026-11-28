package com.example.miniaagent.trace.api.controller;

import com.example.miniaagent.auth.UserContext;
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
import java.util.Objects;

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
        TraceDetail detail = traceService.find(traceId)
                .orElseThrow(() -> new BusinessException(404, "执行轨迹不存在: " + traceId));

        // 归属校验放在查出来之后：轨迹详情只有一份，二次条件查询反而更绕。
        // 越权时返回 404 而不是 403，避免暴露「这个 traceId 真实存在」
        if (!UserContext.isAdmin()
                && !Objects.equals(detail.trace().getUserId(), UserContext.requireUserId())) {
            throw new BusinessException(404, "执行轨迹不存在: " + traceId);
        }
        return R.success(TraceDetailVO.from(detail));
    }

    /**
     * 查询轨迹列表
     * <p>
     * 两种维度二选一：按会话（单 Agent 场景）或按协作链（多 Agent 串行场景）。
     *
     * @param conversationId 会话 ID
     * @param chainId        协作链 ID
     * @param limit          最多返回条数，默认 20、上限 200
     * @return 轨迹摘要列表；按会话查询时倒序，按链查询时正序（执行顺序）
     */
    @GetMapping
    public R<List<TraceSummaryVO>> list(@RequestParam(required = false) String conversationId,
                                        @RequestParam(required = false) String chainId,
                                        @RequestParam(defaultValue = "20") int limit) {
        // 管理员看全量，普通用户只看自己的；null 表示不加归属条件
        String scope = UserContext.isAdmin() ? null : UserContext.requireUserId();

        if (StringUtils.hasText(chainId)) {
            log.info("查询协作链轨迹: chainId={}, limit={}", chainId, limit);
            return R.success(traceService.listByChain(chainId, scope, limit).stream()
                    .map(TraceSummaryVO::from)
                    .toList());
        }
        if (!StringUtils.hasText(conversationId)) {
            throw new BusinessException(400, "conversationId 与 chainId 至少提供一个");
        }
        log.info("查询会话轨迹列表: conversationId={}, limit={}", conversationId, limit);
        List<TraceSummaryVO> traces = traceService.listByConversation(conversationId, scope, limit)
                .stream()
                .map(TraceSummaryVO::from)
                .toList();
        return R.success(traces);
    }
}
