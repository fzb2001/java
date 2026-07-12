package com.example.miniaagent.runtime.pipeline;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Pipeline 默认实现
 * <p>
 * 通过 Spring 的 @Autowired List<PipelineNode> 自动收集所有实现 PipelineNode 接口的 Bean。
 * 新增节点只需添加 @Component 注解，无需修改此处代码。
 * <p>
 * 未来架构演进：
 * Pipeline 将越来越轻，不再直接调用 node.execute()，
 * 而是通过 NodeExecutor.execute(node, context) 执行，
 * 由 NodeExecutor 负责：before、after、retry、timeout、exception、metric。
 */
@Slf4j
@Component
public class DefaultPipeline implements Pipeline {

    private final List<PipelineNode> nodes;

    @Autowired
    public DefaultPipeline(List<PipelineNode> nodes) {
        this.nodes = nodes;
    }

    @PostConstruct
    public void init() {
        log.info("========== Pipeline Initialized ==========");
        log.info("Total nodes: {}", nodes.size());
        nodes.forEach(node -> log.info("Registered node: {}", node.getName()));
        log.info("========== Pipeline Ready ==========");
    }

    @Override
    public Pipeline addNode(PipelineNode node) {
        log.info("Adding node to pipeline: {}", node.getName());
        nodes.add(node);
        return this;
    }

    @Override
    public List<PipelineNode> getNodes() {
        return nodes;
    }

    @Override
    public RuntimeResult execute(Agent agent, AgentContext context, RuntimeResult result) {
        log.info("========== Pipeline Started ==========");
        log.info("Total nodes: {}", nodes.size());

        for (int i = 0; i < nodes.size(); i++) {
            PipelineNode node = nodes.get(i);
            log.info("Executing node [{}/{}]: {}", i + 1, nodes.size(), node.getName());

            try {
                result = node.execute(agent, context, result);
            } catch (Exception e) {
                log.error("Error executing node: {}", node.getName(), e);
                throw e;
            }

            log.info("Node {} completed", node.getName());
        }

        log.info("========== Pipeline Finished ==========");
        return result;
    }
}