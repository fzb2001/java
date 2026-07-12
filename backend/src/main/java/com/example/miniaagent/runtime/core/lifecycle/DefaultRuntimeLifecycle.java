package com.example.miniaagent.runtime.core.lifecycle;

import com.example.miniaagent.agent.domain.Agent;
import com.example.miniaagent.agent.domain.AgentContext;
import com.example.miniaagent.common.enums.State;
import com.example.miniaagent.runtime.api.vo.RuntimeResult;
import com.example.miniaagent.runtime.pipeline.Pipeline;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Runtime 生命周期默认实现
 * <p>
 * 负责管理 Agent 执行的完整生命周期：
 * start() → Pipeline.execute() → finish() / failed()
 * <p>
 * 在各个阶段执行状态转换和钩子回调。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DefaultRuntimeLifecycle implements RuntimeLifecycle {

    private final Pipeline pipeline;

    private volatile LifecycleStage currentStage = LifecycleStage.INITIALIZED;

    @Override
    public RuntimeResult start(Agent agent, AgentContext context, RuntimeResult result) {
        log.info("========== Lifecycle Start ==========");
        log.info("Agent: {}", agent.getName());
        log.info("Changing stage from {} to {}", currentStage, LifecycleStage.STARTED);
        
        currentStage = LifecycleStage.STARTED;
        
        log.info("Changing state to RUNNING...");
        context.setState(State.RUNNING);
        
        log.info("Lifecycle Start completed");
        return result;
    }

    @Override
    public RuntimeResult execute(Agent agent, AgentContext context, RuntimeResult result) {
        log.info("========== Lifecycle Execute ==========");
        log.info("Changing stage from {} to {}", currentStage, LifecycleStage.EXECUTING);
        
        currentStage = LifecycleStage.EXECUTING;
        
        log.info("Executing Pipeline...");
        result = pipeline.execute(agent, context, result);
        
        log.info("Lifecycle Execute completed");
        return result;
    }

    @Override
    public RuntimeResult finish(Agent agent, AgentContext context, RuntimeResult result) {
        log.info("========== Lifecycle Finish ==========");
        log.info("Changing stage from {} to {}", currentStage, LifecycleStage.FINISHED);
        
        currentStage = LifecycleStage.FINISHED;
        
        log.info("Changing state to FINISHED...");
        context.setState(State.FINISHED);
        
        result.setSuccess(true);
        result.setMessage("Execution completed successfully");
        
        log.info("Lifecycle Finish completed");
        return result;
    }

    @Override
    public RuntimeResult failed(Agent agent, AgentContext context, RuntimeResult result, Exception e) {
        log.info("========== Lifecycle Failed ==========");
        log.info("Changing stage from {} to {}", currentStage, LifecycleStage.FAILED);
        
        currentStage = LifecycleStage.FAILED;
        
        log.error("Runtime execution failed", e);
        
        log.info("Changing state to FAILED...");
        context.setState(State.FAILED);
        
        result.setSuccess(false);
        result.setMessage("Execution failed: " + e.getMessage());
        result.setErrorMessage(e.getMessage());
        
        log.info("Lifecycle Failed completed");
        return result;
    }

    @Override
    public LifecycleStage getCurrentStage() {
        return currentStage;
    }
}