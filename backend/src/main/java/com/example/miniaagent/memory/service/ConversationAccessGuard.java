package com.example.miniaagent.memory.service;

import com.example.miniaagent.auth.UserContext;
import com.example.miniaagent.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 会话访问校验
 * <p>
 * 为什么需要它：会话 ID 由前端生成并放在请求体里。
 * 如果只校验「查消息」这个接口，攻击者仍然可以用别人的 conversationId 调
 * {@code /api/runtime/execute}——模型会加载那段历史，回答里就会带上别人的上下文。
 * 也就是说，历史泄露不发生在读取接口，而发生在「写入时顺手加载历史」这一步。
 * <p>
 * 三条入口（同步执行、流式执行、多 Agent 协作）统一走这里，避免只在其中一处补校验。
 */
@Component
@RequiredArgsConstructor
public class ConversationAccessGuard {

    private final MemoryService memoryService;

    /**
     * 校验当前用户可用该会话；未提供会话 ID 时直接放行（每轮独立，不需要历史）
     *
     * @param conversationId 会话 ID
     * @throws BusinessException 404 会话存在但不属于当前用户
     */
    public void requireAccessible(String conversationId) {
        if (!StringUtils.hasText(conversationId) || UserContext.isAdmin()) {
            return;
        }
        if (!memoryService.isAccessibleBy(conversationId, UserContext.requireUserId())) {
            // 与「不存在」同一响应：不告诉调用方这个 ID 是真的
            throw new BusinessException(404, "会话不存在");
        }
    }
}
