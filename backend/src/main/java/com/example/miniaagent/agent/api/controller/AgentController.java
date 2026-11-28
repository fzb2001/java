package com.example.miniaagent.agent.api.controller;

import com.example.miniaagent.agent.api.dto.AgentCreateRequest;
import com.example.miniaagent.agent.api.dto.AgentUpdateRequest;
import com.example.miniaagent.agent.api.vo.AgentVO;
import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.service.AgentAccessGuard;
import com.example.miniaagent.agent.service.AgentService;
import com.example.miniaagent.auth.UserContext;
import com.example.miniaagent.auth.UserPrincipal;
import com.example.miniaagent.common.response.R;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Agent 控制器
 * <p>
 * 提供 Agent 的 CRUD REST API 接口。
 * <p>
 * 请求侧使用 DTO + Bean Validation，响应侧使用 VO，
 * 不直接暴露领域实体（避免泄露 {@code @TableName} 等持久化细节）。
 */
@Slf4j
@RestController
@RequestMapping("/api/agent")
@RequiredArgsConstructor
public class AgentController {

    private final AgentService agentService;
    private final AgentAccessGuard accessGuard;

    /**
     * 创建 Agent
     *
     * @param request 创建请求
     * @return 创建成功的 Agent
     */
    @PostMapping
    public R<AgentVO> create(@Valid @RequestBody AgentCreateRequest request) {
        log.info("创建 Agent: {}", request.getName());

        Agent agent = new Agent();
        agent.setName(request.getName());
        agent.setDescription(request.getDescription());
        agent.setSystemPrompt(request.getSystemPrompt());
        // 归属只能来自令牌：请求体里带 ownerId 会让任何人都能把 Agent 挂到别人名下
        agent.setOwnerId(UserContext.require().id());

        return R.success(AgentVO.from(agentService.create(agent)));
    }

    /**
     * 根据 ID 查询 Agent
     *
     * @param id Agent ID
     * @return Agent 信息；不存在或无权访问时返回 404
     */
    @GetMapping("/{id}")
    public R<AgentVO> getById(@PathVariable Long id) {
        log.info("查询 Agent: id={}", id);
        return R.success(AgentVO.from(accessGuard.requireUsable(id)));
    }

    /**
     * 查询当前用户可见的 Agent
     * <p>
     * 普通用户：自己创建的 + 平台内置（owner 为空）；
     * 管理员：全部。没有「全部 Agent」这个独立接口——
     * 一个接口两种语义比两个接口更容易在前端漏判角色。
     *
     * @return Agent 列表
     */
    @GetMapping
    public R<List<AgentVO>> list() {
        UserPrincipal principal = UserContext.require();
        log.info("查询 Agent 列表: userId={}, admin={}", principal.id(), principal.isAdmin());

        List<Agent> agents = principal.isAdmin()
                ? agentService.list()
                : agentService.listVisibleTo(principal.id());
        return R.success(agents.stream().map(AgentVO::from).toList());
    }

    /**
     * 更新 Agent
     * <p>
     * 先校验可管理性再改：否则「改一个不存在的 ID」会先走到 update 再报 404，
     * 错误信息虽然一样，但白白多一次写库。
     *
     * @param id      Agent ID
     * @param request 更新请求
     * @return 更新成功的 Agent
     */
    @PutMapping("/{id}")
    public R<AgentVO> update(@PathVariable Long id, @Valid @RequestBody AgentUpdateRequest request) {
        log.info("更新 Agent: id={}", id);
        accessGuard.requireManageable(id);

        Agent agent = new Agent();
        agent.setId(id);
        agent.setName(request.getName());
        agent.setDescription(request.getDescription());
        agent.setSystemPrompt(request.getSystemPrompt());

        return R.success(AgentVO.from(agentService.update(agent)));
    }

    /**
     * 删除 Agent
     *
     * @param id Agent ID
     * @return 删除结果
     */
    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id) {
        log.info("删除 Agent: id={}", id);
        accessGuard.requireManageable(id);
        agentService.deleteById(id);
        return R.success();
    }
}
