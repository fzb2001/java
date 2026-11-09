package com.example.miniaagent.agent.api.controller;

import com.example.miniaagent.agent.api.dto.AgentCreateRequest;
import com.example.miniaagent.agent.api.dto.AgentUpdateRequest;
import com.example.miniaagent.agent.api.vo.AgentVO;
import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.service.AgentService;
import com.example.miniaagent.common.exception.BusinessException;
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

        return R.success(AgentVO.from(agentService.create(agent)));
    }

    /**
     * 根据 ID 查询 Agent
     *
     * @param id Agent ID
     * @return Agent 信息；不存在时返回 404 错误
     */
    @GetMapping("/{id}")
    public R<AgentVO> getById(@PathVariable Long id) {
        log.info("查询 Agent: id={}", id);
        Agent agent = agentService.getById(id);
        if (agent == null) {
            throw new BusinessException(404, "Agent 不存在");
        }
        return R.success(AgentVO.from(agent));
    }

    /**
     * 查询所有 Agent
     *
     * @return Agent 列表
     */
    @GetMapping
    public R<List<AgentVO>> list() {
        log.info("查询所有 Agent");
        return R.success(agentService.list().stream().map(AgentVO::from).toList());
    }

    /**
     * 更新 Agent
     *
     * @param id      Agent ID
     * @param request 更新请求
     * @return 更新成功的 Agent
     */
    @PutMapping("/{id}")
    public R<AgentVO> update(@PathVariable Long id, @Valid @RequestBody AgentUpdateRequest request) {
        log.info("更新 Agent: id={}", id);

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
        agentService.deleteById(id);
        return R.success();
    }
}
