package com.example.miniaagent.memory.api.controller;

import com.example.miniaagent.auth.UserContext;
import com.example.miniaagent.common.exception.BusinessException;
import com.example.miniaagent.common.response.R;
import com.example.miniaagent.memory.api.vo.ChatMessageVO;
import com.example.miniaagent.memory.service.MemoryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 会话消息查询接口
 * <p>
 * 供网页端加载历史对话使用：打开某个会话时拉取最近若干条消息，
 * 与服务端注入 Planner 的历史窗口（{@code app.memory.window-size}）互相独立——
 * 窗口决定"模型看到多少"，本接口决定"用户看到多少"。
 * <p>
 * 返回的 {@code content} 是这一轮的**结论**（用户原话或最终报告），不含推理过程；
 * 每一步用什么工具、耗时、为什么这么选，属于执行轨迹，由 M2 的 Trace 接口提供。
 */
@Slf4j
@RestController
@RequestMapping("/api/conversations")
@RequiredArgsConstructor
public class ConversationController {

    private final MemoryService memoryService;

    /**
     * 查询会话消息（按时间正序）
     *
     * @param conversationId 会话 ID（前端生成的 UUID）
     * @param limit          最多返回条数，默认 50、上限 200
     * @return 消息列表；会话不存在时返回空列表（集合资源语义，不返回 404）
     */
    @GetMapping("/{conversationId}/messages")
    public R<List<ChatMessageVO>> listMessages(@PathVariable String conversationId,
                                               @RequestParam(defaultValue = "50") int limit) {
        log.info("查询会话消息: conversationId={}, limit={}", conversationId, limit);

        // 越权与不存在返回同一个 404：会话 ID 是 UUID，但仍不该让「存在性」可被探测
        if (!UserContext.isAdmin()
                && !memoryService.isAccessibleBy(conversationId, UserContext.requireUserId())) {
            throw new BusinessException(404, "会话不存在");
        }

        return R.success(memoryService.listMessages(conversationId, limit)
                .stream()
                .map(ChatMessageVO::from)
                .toList());
    }
}
