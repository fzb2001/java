package com.example.miniaagent.agent.api.controller;

import com.example.miniaagent.common.response.R;
import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.service.AgentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Agent 控制器
 * <p>
 * 提供 Agent 的 CRUD REST API 接口。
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
     * @param agent Agent 实体
     * @return 创建成功的 Agent
     */
    @PostMapping
    public R<Agent> create(@RequestBody Agent agent) {
        log.info("创建 Agent: {}", agent.getName());
        Agent created = agentService.create(agent);
        return R.success(created);
    }

    /**
     * 根据 ID 查询 Agent
     *
     * @param id Agent ID
     * @return Agent 实体
     */
    @GetMapping("/{id}")
    public R<Agent> getById(@PathVariable Long id) {
        log.info("查询 Agent: id={}", id);
        Agent agent = agentService.getById(id);
        return R.success(agent);
    }

    /**
     * 查询所有 Agent
     *
     * @return Agent 列表
     */
    @GetMapping
    public R<List<Agent>> list() {
        log.info("查询所有 Agent");
        List<Agent> agents = agentService.list();
        return R.success(agents);
    }

    /**
     * 更新 Agent
     *
     * @param id    Agent ID
     * @param agent 更新内容
     * @return 更新成功的 Agent
     */
    @PutMapping("/{id}")
    public R<Agent> update(@PathVariable Long id, @RequestBody Agent agent) {
        log.info("更新 Agent: id={}", id);
        agent.setId(id);
        Agent updated = agentService.update(agent);
        return R.success(updated);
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