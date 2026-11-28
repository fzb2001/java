package com.example.miniaagent.agent.service;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.auth.UserContext;
import com.example.miniaagent.auth.UserPrincipal;
import com.example.miniaagent.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Agent 访问校验
 * <p>
 * 单独抽出来而不是散在各个 Controller 里，是因为「能不能用这个 Agent」被
 * 三个入口重复问到：同步执行、流式执行、多 Agent 协作。校验写三遍，
 * 迟早有一处忘记加——那正是水平越权最常见的来源。
 * <p>
 * 两类权限刻意分开：
 * <ul>
 *   <li>{@link #requireUsable}：能执行即可。平台内置 Agent（owner 为空）所有人可用</li>
 *   <li>{@link #requireManageable}：能改能删。平台内置只有管理员能动</li>
 * </ul>
 * 他人私有 Agent 一律返回 404 而不是 403：403 等于告诉对方「这个 ID 存在，只是不给你看」，
 * 攻击者可以据此枚举资源。对调用方而言，「不存在」与「无权」没有行为差别。
 */
@Component
@RequiredArgsConstructor
public class AgentAccessGuard {

    private final AgentService agentService;

    /**
     * 校验当前用户可以使用该 Agent
     *
     * @param agentId Agent ID
     * @return Agent 实体
     * @throws BusinessException 404 不存在或不可见
     */
    public Agent requireUsable(Long agentId) {
        Agent agent = agentService.getById(agentId);
        if (agent == null) {
            throw new BusinessException(404, "Agent 不存在");
        }

        UserPrincipal principal = UserContext.require();
        if (agent.getOwnerId() == null || principal.isAdmin()
                || agent.getOwnerId().equals(principal.id())) {
            return agent;
        }
        throw new BusinessException(404, "Agent 不存在");
    }

    /**
     * 校验当前用户可以修改 / 删除该 Agent
     *
     * @param agentId Agent ID
     * @return Agent 实体
     * @throws BusinessException 404 不存在或不可见；403 平台内置但非管理员
     */
    public Agent requireManageable(Long agentId) {
        Agent agent = agentService.getById(agentId);
        if (agent == null) {
            throw new BusinessException(404, "Agent 不存在");
        }

        UserPrincipal principal = UserContext.require();
        if (principal.isAdmin()) {
            return agent;
        }
        if (agent.getOwnerId() == null) {
            throw new BusinessException(403, "平台内置 Agent 仅管理员可修改");
        }
        if (!agent.getOwnerId().equals(principal.id())) {
            throw new BusinessException(404, "Agent 不存在");
        }
        return agent;
    }
}
